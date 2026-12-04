import KnowledgeHubShared
import SwiftUI

struct TagsView: View {
    @Environment(HubModel.self) private var hub
    @State private var name = ""
    @State private var editing: Tag?
    @State private var deleting: Tag?

    var body: some View {
        Form {
            Section(editing == nil ? "New tag" : "Rename tag") {
                TextField("Tag name", text: $name)
                Button(editing == nil ? "Create tag" : "Save tag name") {
                    hub.run {
                        try await hub.saveTag(id: editing?.id, name: name)
                        resetEditor()
                    }
                }
                .disabled(name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                if editing != nil {
                    Button("Cancel rename") { resetEditor() }
                }
            }
            Section("Tags") {
                if hub.tags.isEmpty { Text("No tags yet.").foregroundStyle(.secondary) }
                ForEach(hub.tags, id: \.id) { tag in
                    VStack(alignment: .leading, spacing: 12) {
                        Text(tag.name)
                        HStack {
                            Button("Rename", systemImage: "pencil") {
                                editing = tag
                                name = tag.name
                            }
                            .accessibilityLabel("Rename \(tag.name)")
                            Spacer()
                            Button("Delete", systemImage: "trash", role: .destructive) { deleting = tag }
                                .accessibilityLabel("Delete \(tag.name)")
                        }
                        .buttonStyle(.borderless)
                    }
                }
            }
        }
        .navigationTitle("Manage tags")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            Button("Refresh", systemImage: "arrow.clockwise") { refresh() }
        }
        .onAppear { refresh() }
        .confirmationDialog("Delete tag?", isPresented: Binding(
            get: { deleting != nil },
            set: { if !$0 { deleting = nil } }
        ), titleVisibility: .visible, presenting: deleting) { tag in
            Button("Delete tag", role: .destructive) {
                hub.run {
                    try await hub.deleteTag(tag.id)
                    if editing?.id == tag.id { resetEditor() }
                }
            }
        }
    }

    private func refresh() { hub.run { try await hub.refreshTags() } }

    private func resetEditor() {
        editing = nil
        name = ""
    }
}

struct TagAssignmentView: View {
    @Environment(HubModel.self) private var hub
    let noteId: String
    @State private var selection: Set<String> = []
    @State private var loaded = false

    var body: some View {
        Form {
            if loaded {
                if hub.tags.isEmpty { Text("No tags available. Create one in Manage tags.") }
                ForEach(hub.tags, id: \.id) { tag in
                    Toggle(tag.name, isOn: Binding(
                        get: { selection.contains(tag.id) },
                        set: { selected in
                            if selected { selection.insert(tag.id) } else { selection.remove(tag.id) }
                        }
                    ))
                }
                Button("Save tags") {
                    hub.run {
                        try await hub.assignTags(selection, to: noteId)
                        if hub.path.last == .assignment(noteId) { hub.path.removeLast() }
                    }
                }
            } else {
                Button("Load tags") { load() }
            }
        }
        .navigationTitle("Assign tags")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { if !loaded { load() } }
    }

    private func load() {
        hub.run {
            try await hub.refreshTags()
            let note = try await hub.loadNote(noteId)
            selection = Set(note.tagIds)
            loaded = true
        }
    }
}

struct AskView: View {
    @Environment(HubModel.self) private var hub
    @State private var question = ""
    @State private var result: (any AskResult)?
    @State private var asking = false

    var body: some View {
        Form {
            Section {
                TextField("Question", text: $question, axis: .vertical)
                    .lineLimit(2...5)
                    .accessibilityIdentifier("ask-question")
                Button("Ask") {
                    hub.run {
                        asking = true
                        result = nil
                        defer { asking = false }
                        result = try await hub.ask(question)
                    }
                }
                .disabled(question.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                if asking { ProgressView("Asking your notes…") }
            }
            if let answer = result as? AskResultAnswered {
                Section("Answer") { Text(answer.answer).textSelection(.enabled) }
                Section("Sources") {
                    ForEach(answer.sources, id: \.noteId) { source in
                        NavigationLink(value: HubRoute.note(source.noteId)) {
                            VStack(alignment: .leading) {
                                Text(source.title)
                                Text(source.excerpt).foregroundStyle(.secondary)
                            }
                        }
                        .accessibilityLabel("Open source: \(source.title)")
                    }
                }
            } else if result is AskResultInsufficientEvidence {
                Text("There isn’t enough evidence in your indexed notes.")
            }
        }
        .navigationTitle("Ask your notes")
        .navigationBarTitleDisplayMode(.inline)
    }
}
