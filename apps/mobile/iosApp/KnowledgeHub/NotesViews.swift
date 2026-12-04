import KnowledgeHubShared
import SwiftUI

struct NotesView: View {
    @Environment(HubModel.self) private var hub

    var body: some View {
        List {
            Section {
                NavigationLink("New note", value: HubRoute.editor(nil))
                NavigationLink("Manage tags", value: HubRoute.tags)
                NavigationLink("Ask your notes", value: HubRoute.ask)
                Menu {
                    Button("All tags") { select(nil) }
                    ForEach(hub.tags, id: \.id) { tag in
                        Button(tag.name) { select(tag.id) }
                    }
                } label: {
                    Label(hub.tags.first { $0.id == hub.filter }?.name ?? "All tags", systemImage: "line.3.horizontal.decrease")
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .contentShape(Rectangle())
                }
                .accessibilityHint("Filter notes by tag")
                .accessibilityIdentifier("note-filter")
            }
            Section("Notes") {
                if hub.notes.isEmpty && !hub.listNeedsLoad {
                    Text(hub.filter == nil ? "No notes yet." : "No notes match this tag.")
                        .foregroundStyle(.secondary)
                }
                ForEach(hub.notes, id: \.id) { note in
                    NavigationLink(value: HubRoute.note(note.id)) {
                        VStack(alignment: .leading) {
                            Text(note.title)
                            Text(indexingLabel(note.indexingStatus))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                    .accessibilityLabel(note.title)
                    .accessibilityValue(indexingLabel(note.indexingStatus))
                }
                if hub.nextOffset != nil {
                    Button("Load more") { hub.run { try await hub.loadList(filter: hub.filter, append: true) } }
                }
            }
        }
        .navigationTitle("Notes")
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button("Sign out") { hub.signOut() }
                    .accessibilityIdentifier(KnowledgeHubApp.isSmokeFixture ? "fixture-sign-out" : "sign-out")
            }
            ToolbarItem(placement: .topBarTrailing) {
                Button("Refresh", systemImage: "arrow.clockwise") {
                    hub.run { try await hub.refreshList() }
                }
            }
        }
        .onAppear {
            if hub.listNeedsLoad { hub.run { try await hub.refreshList() } }
        }
    }

    private func select(_ id: String?) {
        hub.run { try await hub.loadList(filter: id) }
    }
}

struct NoteView: View {
    @Environment(HubModel.self) private var hub
    let id: String
    @State private var note: Note?
    @State private var confirmDelete = false

    var body: some View {
        List {
            if let note {
                Section {
                    Text(note.body.isEmpty ? "This note has no body." : note.body)
                        .textSelection(.enabled)
                    LabeledContent("Created", value: formattedDate(note.createdAt))
                    LabeledContent("Updated", value: formattedDate(note.updatedAt))
                    Text(indexingLabel(note.indexingStatus))
                }
                Section("Tags") {
                    let assigned = hub.tags.filter { note.tagIds.contains($0.id) }
                    if assigned.isEmpty { Text("No tags assigned.").foregroundStyle(.secondary) }
                    ForEach(assigned, id: \.id) { tag in Text(tag.name) }
                    NavigationLink("Assign tags", value: HubRoute.assignment(id))
                }
                Section {
                    NavigationLink("Edit note", value: HubRoute.editor(id))
                    if note.indexingStatus != .pending {
                        Button(note.indexingStatus == .failed ? "Retry indexing" : "Reindex note") {
                            hub.run { self.note = try await hub.reindex(id) }
                        }
                    }
                    Button("Delete note", role: .destructive) { confirmDelete = true }
                }
            }
            Button(note == nil ? "Load note" : "Refresh status") { load() }
        }
        .navigationTitle(note?.title ?? "Note")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { load() }
        .confirmationDialog("Delete this note?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete note", role: .destructive) { hub.run { try await hub.deleteNote(id) } }
        }
    }

    private func load() {
        hub.run {
            note = try await hub.loadNote(id)
            try await hub.refreshTags()
        }
    }
}

struct NoteEditor: View {
    @Environment(HubModel.self) private var hub
    let id: String?
    @State private var title = ""
    @State private var content = ""
    @State private var loaded = false

    var body: some View {
        Form {
            if id == nil || loaded {
                TextField("Title", text: $title)
                Section("Body") {
                    TextEditor(text: $content)
                        .frame(minHeight: 160)
                        .accessibilityLabel("Body")
                        .accessibilityIdentifier("note-body")
                }
                Button("Save note") {
                    hub.run {
                        let saved = try await hub.saveNote(id: id, title: title, body: content)
                        if hub.path.last == .editor(id) {
                            hub.path.removeLast()
                            if id == nil { hub.path.append(.note(saved.id)) }
                        }
                    }
                }
                .disabled(title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            } else {
                Button("Load draft") { load() }
            }
        }
        .navigationTitle(id == nil ? "New note" : "Edit note")
        .onAppear { load() }
    }

    private func load() {
        guard let id, !loaded else { return }
        hub.run {
            let note = try await hub.loadNote(id)
            title = note.title
            content = note.body
            loaded = true
        }
    }
}

private func indexingLabel(_ status: IndexingStatus) -> String {
    switch status {
    case .ready: "Ready for Ask"
    case .failed: "Indexing failed"
    default: "Indexing pending"
    }
}

private func formattedDate(_ value: String) -> String {
    let formatter = ISO8601DateFormatter()
    formatter.formatOptions.insert(.withFractionalSeconds)
    if let date = formatter.date(from: value) ?? ISO8601DateFormatter().date(from: value) {
        return date.formatted(date: .abbreviated, time: .shortened)
    }
    return value
}
