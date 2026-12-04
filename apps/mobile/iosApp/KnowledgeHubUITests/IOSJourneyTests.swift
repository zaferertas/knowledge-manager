import XCTest

final class IOSJourneyTests: XCTestCase {
    @MainActor
    func testCoreJourneyAgainstHTTPSFixture() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        let email = "ios-\(UUID().uuidString)@example.test"
        let password = "SyntheticSmokePassword93"
        app.launch()
        let signOut = app.buttons["fixture-sign-out"]
        let createAccount = app.buttons["fixture-account-mode"]
        if signOut.waitForExistence(timeout: 3) { tap(signOut) }
        guard createAccount.waitForExistence(timeout: 10) else {
            throw XCTSkip("The journey requires the disposable HTTPS fixture and a clean sign-in screen.")
        }
        tap(createAccount)
        enter(email, into: app.textFields["Email"])
        enter(password, into: app.secureTextFields["Password"])
        tap(app.buttons["Register"])
        tapAfterPasswordPrompt(app, target: app.buttons["New note"])
        enter("Field station", into: app.textFields["Title"])
        let body = app.textViews["note-body"]
        shown(body)
        XCTAssertEqual(body.label, "Body")
        tapAfterPasswordPrompt(app, target: body)
        body.typeText("The field station uses a yellow radio.")
        tap(app.buttons["Save note"])
        waitForIndexing(app)
        tap(app.buttons["Reindex note"])
        waitForIndexing(app)
        back(app)

        tap(app.buttons["Manage tags"])
        enter("travel", into: app.textFields["Tag name"])
        tap(app.buttons["Create tag"])
        tap(app.buttons["Rename travel"])
        replace("fieldwork", in: app.textFields["Tag name"], oldLength: 6)
        tap(app.buttons["Save tag name"])
        back(app)

        tap(app.buttons["Field station"])
        tap(app.buttons["Assign tags"])
        let tagSwitch = app.switches["fieldwork"]
        shown(tagSwitch)
        tagSwitch.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()
        XCTAssertEqual(tagSwitch.value as? String, "1")
        tap(app.buttons["Save tags"])
        shown(app.staticTexts["fieldwork"])
        back(app)
        let filter = app.buttons["note-filter"]
        shown(filter)
        filter.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.5)).tap()
        tap(app.descendants(matching: .any)["fieldwork"].firstMatch)
        XCTAssertEqual(filter.label, "fieldwork")
        shown(app.buttons["Field station"])

        tap(app.buttons["Ask your notes"])
        let question = app.descendants(matching: .any)["ask-question"].firstMatch
        enter("How is the weather?", into: question)
        tap(app.buttons["Ask"])
        shown(app.alerts["Request failed"].staticTexts["The AI service is unavailable. Try again."])
        tap(app.alerts.buttons["OK"])
        replace("What is the wind speed?", in: question, oldLength: "How is the weather?".count)
        tap(app.buttons["Ask"])
        shown(app.staticTexts["There isn’t enough evidence in your indexed notes."])
        replace("What color is the radio?", in: question, oldLength: "What is the wind speed?".count)
        tap(app.buttons["Ask"])
        tap(app.buttons["Open source: Field station"])
        shown(app.staticTexts["The field station uses a yellow radio."])
        tap(app.buttons["Edit note"])
        replace("Updated field station", in: app.textFields["Title"], oldLength: "Field station".count)
        tap(app.buttons["Save note"])
        shown(app.navigationBars["Updated field station"])

        app.terminate()
        app.launch()
        tap(app.buttons["Updated field station"])
        tap(app.buttons["Delete note"])
        tap(app.sheets.buttons["Delete note"])
        shown(app.staticTexts["No notes yet."])
        tap(app.buttons["Manage tags"])
        tap(app.buttons["Delete fieldwork"])
        tap(app.sheets.buttons["Delete tag"])
        shown(app.staticTexts["No tags yet."])
        back(app)
        tap(signOut)
        enter(email, into: app.textFields["Email"])
        enter(password, into: app.secureTextFields["Password"])
        tap(app.buttons["Sign in"])
        shown(app.staticTexts["No notes yet."])
        tapAfterPasswordPrompt(app, target: signOut)
    }

    @MainActor
    private func tapAfterPasswordPrompt(_ app: XCUIApplication, target: XCUIElement) {
        let local = app.descendants(matching: .any)["Not Now"].firstMatch
        let system = XCUIApplication(bundleIdentifier: "com.apple.springboard")
            .descendants(matching: .any)["Not Now"].firstMatch
        let ready = NSPredicate { _, _ in
            (local.exists && local.isHittable) || (system.exists && system.isHittable) ||
                (target.exists && target.isHittable && target.isEnabled)
        }
        XCTAssertEqual(XCTWaiter.wait(for: [XCTNSPredicateExpectation(predicate: ready, object: nil)],
                                      timeout: 25), .completed, app.debugDescription)
        if local.exists && local.isHittable {
            local.tap()
            XCTAssertTrue(local.waitForNonExistence(timeout: 5))
        } else if system.exists && system.isHittable {
            system.tap()
            XCTAssertTrue(system.waitForNonExistence(timeout: 5))
        }
        waitUntilHittable(target)
        tap(target)
    }

    @MainActor
    private func waitForIndexing(_ app: XCUIApplication) {
        let ready = app.staticTexts["Ready for Ask"]
        for _ in 0..<12 {
            if ready.waitForExistence(timeout: 1) { return }
            tap(app.buttons["Refresh status"])
        }
        shown(ready)
    }

    @MainActor
    private func back(_ app: XCUIApplication) {
        tap(app.navigationBars.firstMatch.buttons.firstMatch)
    }

    @MainActor
    private func shown(_ element: XCUIElement) {
        XCTAssertTrue(element.exists || element.waitForExistence(timeout: 20), element.debugDescription)
    }

    @MainActor
    private func waitUntilHittable(_ element: XCUIElement) {
        let hittable = NSPredicate { _, _ in element.exists && element.isHittable }
        XCTAssertEqual(XCTWaiter.wait(for: [XCTNSPredicateExpectation(predicate: hittable, object: nil)],
                                      timeout: 15), .completed, element.debugDescription)
    }

    @MainActor
    private func tap(_ element: XCUIElement) {
        shown(element)
        if !element.isEnabled {
            let enabled = NSPredicate(format: "enabled == true")
            XCTAssertEqual(XCTWaiter.wait(for: [XCTNSPredicateExpectation(predicate: enabled, object: element)],
                                          timeout: 20), .completed, element.debugDescription)
        }
        element.tap()
    }

    @MainActor
    private func enter(_ value: String, into field: XCUIElement) {
        tap(field)
        field.typeText(value)
    }

    @MainActor
    private func replace(_ value: String, in field: XCUIElement, oldLength: Int) {
        tap(field)
        field.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: oldLength) + value)
    }
}
