import Foundation
import KnowledgeHubShared
import Observation

enum SessionPhase {
    case restoring, restoreFailed, signedOut, signedIn
}

enum HubRoute: Hashable {
    case note(String), editor(String?), tags, assignment(String), ask
}

@MainActor
@Observable
final class HubModel {
    private let api: KtorApi
    var phase = SessionPhase.restoring
    var path: [HubRoute] = []
    var busy = false
    var error: String?
    var notes: [Note] = []
    var tags: [Tag] = []
    var filter: String?
    var nextOffset: Int32?
    var listNeedsLoad = true

    init(apiOrigin: String, deploymentOrigin: String) {
        api = KeychainSessionStorageKt.createPersistentApi(
            apiOrigin: apiOrigin, deploymentOrigin: deploymentOrigin
        )
    }

    deinit { api.close() }

    // Keep requests alive across SwiftUI view updates and foreground transitions.
    func run(_ operation: @escaping @MainActor () async throws -> Void) {
        guard !busy else { return }
        busy = true
        error = nil
        Task {
            defer { busy = false }
            do {
                try await operation()
            } catch {
                report(error)
            }
        }
    }

    func restore() {
        run {
            self.phase = .restoring
            do {
                _ = try await self.api.me()
                self.phase = .signedIn
            } catch {
                self.phase = .restoreFailed
                throw error
            }
        }
    }

    func authenticate(email: String, password: String, registering: Bool) async throws {
        let credentials = Credentials(email: email, password: password)
        if registering {
            _ = try await api.register(credentials: credentials)
        } else {
            _ = try await api.login(credentials: credentials)
        }
        phase = .signedIn
    }

    func signOut() {
        run {
            try await self.api.logout()
            self.clearSession()
        }
    }

    func loadList(filter: String?, append: Bool = false) async throws {
        let page = try await api.notes(tagId: filter, offset: append ? nextOffset ?? 0 : 0, limit: 20)
        notes = append ? notes + page.items : page.items
        self.filter = filter
        nextOffset = page.nextOffset?.int32Value
        listNeedsLoad = false
    }

    func refreshList() async throws {
        tags = try await api.tags()
        let currentFilter = filter.flatMap { id in tags.contains { $0.id == id } ? id : nil }
        try await loadList(filter: currentFilter)
    }

    func loadNote(_ id: String) async throws -> Note { try await api.note(id: id) }

    func saveNote(id: String?, title: String, body: String) async throws -> Note {
        let note: Note
        if let id {
            note = try await api.updateNote(id: id, content: UpdateNote(title: title, body: body))
        } else {
            note = try await api.createNote(content: CreateNote(title: title, body: body))
        }
        listNeedsLoad = true
        return note
    }

    func deleteNote(_ id: String) async throws {
        try await api.deleteNote(id: id)
        listNeedsLoad = true
        if path.last == .note(id) { path.removeLast() }
    }

    func reindex(_ id: String) async throws -> Note {
        try await api.reindexNote(id: id)
        listNeedsLoad = true
        return try await loadNote(id)
    }

    func assignTags(_ ids: Set<String>, to noteId: String) async throws {
        try await api.assignTags(id: noteId, tagIds: ids.sorted())
        listNeedsLoad = true
    }

    func refreshTags() async throws { tags = try await api.tags() }

    func saveTag(id: String?, name: String) async throws {
        if let id {
            let tag = try await api.renameTag(id: id, name: name)
            tags = tags.map { $0.id == id ? tag : $0 }
        } else {
            let tag = try await api.createTag(name: name)
            tags.append(tag)
        }
    }

    func deleteTag(_ id: String) async throws {
        try await api.deleteTag(id: id)
        tags.removeAll { $0.id == id }
        if filter == id { filter = nil }
        listNeedsLoad = true
    }

    func ask(_ question: String) async throws -> any AskResult {
        try await api.ask(question: question)
    }

    private func clearSession(nextPhase: SessionPhase = .signedOut) {
        path = []
        notes = []
        tags = []
        filter = nil
        nextOffset = nil
        listNeedsLoad = true
        phase = nextPhase
    }

    private func report(_ failure: any Error) {
        let cause = (failure as NSError).kotlinException
        if let http = cause as? ApiFailure.Http {
            if http.status == 401, phase != .signedOut {
                clearSession()
                return
            }
            error = http.message
        } else if let apiFailure = cause as? ApiFailure {
            if apiFailure is ApiFailure.SessionRefreshRequired {
                clearSession(nextPhase: .restoreFailed)
            }
            error = apiFailure.message
        } else {
            error = "The request could not be completed. Try again."
        }
    }
}
