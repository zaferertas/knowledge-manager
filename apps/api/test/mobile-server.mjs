import { randomUUID } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { createServer } from 'node:https';
import pg from 'pg';
import { migrateDatabase } from '../../../packages/database/migrate.mjs';
import { createApp } from '../dist/app.js';

const [keyFile, certificateFile, portText = '3443'] = process.argv.slice(2);
const port = Number(portText);
if (!keyFile || !certificateFile || !Number.isInteger(port) || port < 1 || port > 65535) {
  throw new Error('Usage: mobile-server.mjs TLS_KEY TLS_CERT [PORT]');
}
const tls = { key: await readFile(keyFile), cert: await readFile(certificateFile), minVersion: 'TLSv1.2' };
const database = `knowledge_hub_native_${randomUUID().replaceAll('-', '')}`;
const config = {
  user: process.env.PGUSER ?? 'knowledge_hub',
  password: process.env.PGPASSWORD ?? 'local-development-only',
  port: Number(process.env.PGPORT ?? process.env.POSTGRES_PORT ?? 5432),
};
const admin = new pg.Client({ ...config, database: process.env.PGDATABASE ?? 'knowledge_hub' });
const pool = new pg.Pool({ ...config, database });
let app;
let server;
let created = false;

await admin.connect();
try {
  await admin.query(`CREATE DATABASE "${database}"`);
  created = true;
  await migrateDatabase(pool);
  Object.assign(process.env, {
    PGDATABASE: database,
    PGUSER: config.user,
    PGPASSWORD: config.password,
    PGPORT: String(config.port),
    NODE_ENV: 'test',
    WEB_ORIGINS: 'https://native-smoke.example.invalid',
  });
  delete process.env.DATABASE_URL;
  app = await createApp(false);
  await app.init();
  server = createServer(tls, app.getHttpAdapter().getInstance());
  await new Promise((resolve, reject) => server.listen(port, '127.0.0.1', resolve).once('error', reject));
  console.log(`Native HTTPS fixture ready at https://127.0.0.1:${port}`);
  await new Promise((resolve) => {
    process.once('SIGINT', resolve);
    process.once('SIGTERM', resolve);
  });
} finally {
  try {
    if (server?.listening) await new Promise((resolve) => server.close(resolve));
    await app?.close();
    await pool.end();
    if (created) await admin.query(`DROP DATABASE "${database}"`);
  } finally {
    await admin.end();
  }
}
