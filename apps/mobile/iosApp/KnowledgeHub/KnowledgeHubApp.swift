import SwiftUI

@main
struct KnowledgeHubApp: App {
    @State private var hub: HubModel?

    init() {
        let info = Bundle.main.infoDictionary
        if let api = info?["KnowledgeHubAPIOrigin"] as? String,
           let web = info?["KnowledgeHubWebOrigin"] as? String,
           Self.isHTTPSOrigin(api), Self.isHTTPSOrigin(web) {
            _hub = State(initialValue: HubModel(apiOrigin: api, deploymentOrigin: web))
        }
    }

    var body: some Scene {
        WindowGroup {
            if let hub {
                HubRoot(hub: hub)
            } else {
                ContentUnavailableView(
                    "Server configuration required", systemImage: "gear",
                    description: Text("Set the HTTPS API and web origins in the Xcode build settings.")
                )
            }
        }
    }

    static var isSmokeFixture: Bool {
        let info = Bundle.main.infoDictionary
        return info?["KnowledgeHubAPIOrigin"] as? String == "https://127.0.0.1:3443" &&
            info?["KnowledgeHubWebOrigin"] as? String == "https://native-smoke.example.invalid"
    }

    private static func isHTTPSOrigin(_ value: String) -> Bool {
        guard let url = URLComponents(string: value) else { return false }
        return url.scheme == "https" && url.host?.isEmpty == false &&
            url.user == nil && url.password == nil && url.path.isEmpty &&
            url.query == nil && url.fragment == nil
    }
}

struct HubRoot: View {
    @Bindable var hub: HubModel

    var body: some View {
        NavigationStack(path: $hub.path) {
            Group {
                switch hub.phase {
                case .restoring:
                    ProgressView("Restoring session…")
                        .task { hub.restore() }
                case .restoreFailed:
                    ContentUnavailableView {
                        Label("Couldn’t restore your session", systemImage: "wifi.exclamationmark")
                    } actions: {
                        Button("Retry") { hub.restore() }
                            .buttonStyle(.borderedProminent)
                    }
                case .signedOut:
                    SignInView()
                case .signedIn:
                    NotesView()
                        .navigationDestination(for: HubRoute.self) { route in
                            switch route {
                            case .note(let id): NoteView(id: id)
                            case .editor(let id): NoteEditor(id: id)
                            case .tags: TagsView()
                            case .assignment(let id): TagAssignmentView(noteId: id)
                            case .ask: AskView()
                            }
                        }
                }
            }
        }
        .environment(hub)
        .disabled(hub.busy)
        .overlay(alignment: .bottom) {
            if hub.busy && hub.phase != .restoring {
                ProgressView()
                    .padding(12)
                    .background(.regularMaterial, in: .capsule)
                    .accessibilityLabel("Working")
            }
        }
        .alert("Request failed", isPresented: Binding(
            get: { hub.error != nil },
            set: { if !$0 { hub.error = nil } }
        )) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(hub.error ?? "")
        }
    }
}

struct SignInView: View {
    @Environment(HubModel.self) private var hub
    @State private var email = ""
    @State private var password = ""
    @State private var registering = false

    var body: some View {
        Form {
            Section {
                TextField("Email", text: $email)
                    .textContentType(.emailAddress)
                    .keyboardType(.emailAddress)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                SecureField("Password", text: $password)
                    .textContentType(registering ? nil : .password)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
            }
            Section {
                Button(registering ? "Register" : "Sign in") {
                    hub.run {
                        try await hub.authenticate(email: email, password: password, registering: registering)
                    }
                }
                .disabled(email.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || password.isEmpty)
                Button(registering ? "Back to sign in" : "Create account") {
                    registering.toggle()
                    password = ""
                }
                .accessibilityIdentifier(KnowledgeHubApp.isSmokeFixture ? "fixture-account-mode" : "account-mode")
            }
        }
        .navigationTitle(registering ? "Create account" : "Knowledge Hub")
    }
}
