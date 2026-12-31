import UIKit
import SwiftUI
import ComposeApp

/// Contrôleur UIKit de l'interface Compose, partagée avec les autres plateformes.
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

/// Écran unique de l'application.
struct ContentView: View {
    var body: some View {
        // Compose déplace lui-même les champs au-dessus du clavier
        ComposeView().ignoresSafeArea(.keyboard)
    }
}
