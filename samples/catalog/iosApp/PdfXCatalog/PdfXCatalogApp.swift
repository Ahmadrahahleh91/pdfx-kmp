import SwiftUI
import PdfXCatalogShared

@main
struct PdfXCatalogApp: App {
    var body: some Scene {
        WindowGroup {
            PdfXCatalogContent()
                .ignoresSafeArea(.container, edges: .all)
                .ignoresSafeArea(.keyboard, edges: .bottom)
        }
    }
}

struct PdfXCatalogContent: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        CatalogBridgeKt.createPdfXCatalogViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
