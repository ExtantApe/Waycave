// Adds the captions and labels listed in <folder>/overlays.tsv to the cave preview's pictures, and builds
// contact-sheet.png from the "contact" lines. Used after ./gradlew previewRenders, on a Mac:
//   swift scripts/preview-captions.swift <folder>
// The renderer only touches pixels, because Java's font library doesn't load on every Mac; this draws the text.
import AppKit

let dir = URL(fileURLWithPath: CommandLine.arguments[1])
let lines = try String(contentsOf: dir.appendingPathComponent("overlays.tsv"), encoding: .utf8).split(separator: "\n").map { $0.components(separatedBy: "\t") }

func load(_ name: String) -> NSBitmapImageRep { NSBitmapImageRep(data: try! Data(contentsOf: dir.appendingPathComponent(name)))! }
func save(_ rep: NSBitmapImageRep, _ name: String) { try! rep.representation(using: .png, properties: [:])!.write(to: dir.appendingPathComponent(name)) }
func color(_ hex: String) -> NSColor {
    let v = Int(hex, radix: 16) ?? 0xFFFFFF
    return NSColor(srgbRed: CGFloat((v >> 16) & 255) / 255, green: CGFloat((v >> 8) & 255) / 255, blue: CGFloat(v & 255) / 255, alpha: 1)
}
func draw(on rep: NSBitmapImageRep, _ body: () -> Void) {
    NSGraphicsContext.saveGraphicsState()
    NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)
    body()
    NSGraphicsContext.restoreGraphicsState()
}
func put(_ text: String, x: Double, y: Double, size: Double, bold: Bool, hex: String, height: Int) {
    let font = bold ? NSFont.boldSystemFont(ofSize: size) : NSFont.systemFont(ofSize: size)
    // Coordinates in the list are from the top left, at the text's baseline.
    let p = NSPoint(x: x, y: Double(height) - y - font.descender)
    (text as NSString).draw(at: NSPoint(x: p.x, y: p.y + font.descender), withAttributes: [.font: font, .foregroundColor: color(hex)])
}

var byFile: [String: [[String]]] = [:]
for l in lines where l.first == "text" { byFile[l[1], default: []].append(l) }
for (file, items) in byFile {
    let rep = load(file)
    draw(on: rep) {
        for l in items { put(l[7], x: Double(l[2])!, y: Double(l[3])!, size: Double(l[4])!, bold: l[5] == "bold", hex: l[6], height: rep.pixelsHigh) }
    }
    save(rep, file)
}

let contact = lines.filter { $0.first == "contact" }
if !contact.isEmpty {
    // A "columns" line sets how many pictures sit side by side (default three).
    let cols = Int(lines.first(where: { $0.first == "columns" })?[1] ?? "3") ?? 3, tw = 600, th = 338, pad = 12, cap = 26
    let rows = (contact.count + cols - 1) / cols
    let w = cols * (tw + pad) + pad, h = rows * (th + cap + pad) + pad + 50
    let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: w, pixelsHigh: h, bitsPerSample: 8, samplesPerPixel: 4, hasAlpha: true, isPlanar: false, colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
    draw(on: rep) {
        NSColor(srgbRed: 0.09, green: 0.09, blue: 0.11, alpha: 1).setFill()
        NSRect(x: 0, y: 0, width: w, height: h).fill()
        put("Waycave preview: renders from the block plan, not game screenshots", x: Double(pad), y: 34, size: 22, bold: true, hex: "ffffff", height: h)
        for (i, l) in contact.enumerated() {
            let img = NSImage(contentsOf: dir.appendingPathComponent(l[1]))!
            let x = pad + (i % cols) * (tw + pad), y = 50 + pad + (i / cols) * (th + cap + pad)
            img.draw(in: NSRect(x: x, y: h - y - th, width: tw, height: th))
            put(l[2], x: Double(x), y: Double(y + th + 18), size: 14, bold: false, hex: "dcdcdc", height: h)
        }
    }
    save(rep, "contact-sheet.png")
}
try? FileManager.default.removeItem(at: dir.appendingPathComponent("overlays.tsv"))
print("Captions added in \(dir.path)")
