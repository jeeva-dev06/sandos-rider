import SandosRiderShared
import SwiftUI
import UIKit

struct ContentView: View {
    let versionName: String
    let defaultApiUrl: String
    let googleMapsApiKey: String

    var body: some View {
        ComposeHostView(
            versionName: versionName,
            defaultApiUrl: defaultApiUrl,
            googleMapsApiKey: googleMapsApiKey
        )
        .ignoresSafeArea(.all)
    }
}

private struct ComposeHostView: UIViewControllerRepresentable {
    let versionName: String
    let defaultApiUrl: String
    let googleMapsApiKey: String

    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController(
            versionName: versionName,
            defaultApiUrl: defaultApiUrl,
            googleMapsApiKey: googleMapsApiKey,
            sandosUpiVpa: "sandos.thoraipakkam@okicici",
            sandosUpiName: "Sandos Thoraipakkam"
        )
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
