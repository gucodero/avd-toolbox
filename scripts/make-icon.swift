// Genera el icono de AVD Toolbox.
//   swift scripts/make-icon.swift <salida.iconset> [preview.png]
// Dibuja todo con Core Graphics (sin SF Symbols, cuya licencia no permite usarlos en iconos de apps)
// sobre una cuadrícula de 1024 px que sigue la plantilla de iconos de macOS: fondo de 824 px con sombra.
import AppKit

let args = CommandLine.arguments
guard args.count >= 2 else {
    FileHandle.standardError.write("uso: make-icon.swift <salida.iconset> [preview.png]\n".data(using: .utf8)!)
    exit(1)
}

func rgb(_ hex: UInt32, _ a: CGFloat = 1) -> CGColor {
    CGColor(srgbRed: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255,
            blue: CGFloat(hex & 0xFF) / 255, alpha: a)
}

func linear(_ ctx: CGContext, _ colors: [CGColor], from: CGPoint, to: CGPoint) {
    let g = CGGradient(colorsSpace: CGColorSpace(name: CGColorSpace.sRGB), colors: colors as CFArray, locations: nil)!
    ctx.drawLinearGradient(g, start: from, end: to, options: [.drawsBeforeStartLocation, .drawsAfterEndLocation])
}

/// Un teléfono centrado en `center`, girado `angle` grados. `front` dibuja la pantalla con el botón de play.
func phone(_ ctx: CGContext, center: CGPoint, angle: CGFloat, body: [CGColor], front: Bool) {
    let w: CGFloat = 300, h: CGFloat = 500, r: CGFloat = 58
    ctx.saveGState()
    ctx.translateBy(x: center.x, y: center.y)
    ctx.rotate(by: angle * .pi / 180)
    let rect = CGRect(x: -w / 2, y: -h / 2, width: w, height: h)

    // Sombra del teléfono sobre el fondo
    ctx.saveGState()
    ctx.setShadow(offset: CGSize(width: 0, height: -14), blur: 34, color: rgb(0x000000, 0.45))
    ctx.addPath(CGPath(roundedRect: rect, cornerWidth: r, cornerHeight: r, transform: nil))
    ctx.setFillColor(body[0])
    ctx.fillPath()
    ctx.restoreGState()

    // Cuerpo con degradado
    ctx.saveGState()
    ctx.addPath(CGPath(roundedRect: rect, cornerWidth: r, cornerHeight: r, transform: nil))
    ctx.clip()
    linear(ctx, body, from: CGPoint(x: 0, y: h / 2), to: CGPoint(x: 0, y: -h / 2))
    ctx.restoreGState()

    // Pantalla
    let screen = rect.insetBy(dx: 20, dy: 20)
    let sr = r - 20
    ctx.saveGState()
    ctx.addPath(CGPath(roundedRect: screen, cornerWidth: sr, cornerHeight: sr, transform: nil))
    ctx.clip()
    linear(ctx, front ? [rgb(0x16302A), rgb(0x0B1714)] : [rgb(0x0F2620, 0.9), rgb(0x0A1915, 0.9)],
           from: CGPoint(x: 0, y: screen.maxY), to: CGPoint(x: 0, y: screen.minY))
    ctx.restoreGState()

    if front {
        // Cámara frontal
        ctx.setFillColor(rgb(0x3DDC84, 0.55))
        ctx.fillEllipse(in: CGRect(x: -11, y: screen.maxY - 44, width: 22, height: 22))

        // Botón de play: triángulo redondeado
        let s: CGFloat = 150
        let tri = CGMutablePath()
        tri.move(to: CGPoint(x: -s * 0.36, y: s * 0.5))
        tri.addLine(to: CGPoint(x: s * 0.52, y: 0))
        tri.addLine(to: CGPoint(x: -s * 0.36, y: -s * 0.5))
        tri.closeSubpath()
        ctx.saveGState()
        ctx.translateBy(x: 6, y: -6)
        ctx.addPath(tri)
        ctx.setLineJoin(.round)
        ctx.setLineWidth(34)
        ctx.setStrokeColor(rgb(0x3DDC84))
        ctx.setFillColor(rgb(0x3DDC84))
        ctx.setShadow(offset: .zero, blur: 40, color: rgb(0x3DDC84, 0.55))
        ctx.drawPath(using: .fillStroke)
        ctx.restoreGState()

        // Barra de navegación
        ctx.setFillColor(rgb(0x3DDC84, 0.45))
        ctx.addPath(CGPath(roundedRect: CGRect(x: -48, y: screen.minY + 22, width: 96, height: 12),
                           cornerWidth: 6, cornerHeight: 6, transform: nil))
        ctx.fillPath()
    }
    ctx.restoreGState()
}

/// Dibuja el icono en un lienzo lógico de 1024×1024 (origen abajo a la izquierda).
func drawIcon(_ ctx: CGContext) {
    // Fondo: squircle de 824 px centrado, con sombra como el resto de iconos de macOS
    let bg = CGRect(x: 100, y: 100, width: 824, height: 824)
    let bgPath = CGPath(roundedRect: bg, cornerWidth: 186, cornerHeight: 186, transform: nil)
    ctx.saveGState()
    ctx.setShadow(offset: CGSize(width: 0, height: -10), blur: 24, color: rgb(0x000000, 0.35))
    ctx.addPath(bgPath)
    ctx.setFillColor(rgb(0x14241F))
    ctx.fillPath()
    ctx.restoreGState()

    ctx.saveGState()
    ctx.addPath(bgPath)
    ctx.clip()
    linear(ctx, [rgb(0x24423A), rgb(0x0C1A16)], from: CGPoint(x: 512, y: 924), to: CGPoint(x: 512, y: 100))
    // Brillo verde detrás de los teléfonos
    let glow = CGGradient(colorsSpace: CGColorSpace(name: CGColorSpace.sRGB),
                          colors: [rgb(0x3DDC84, 0.32), rgb(0x3DDC84, 0)] as CFArray, locations: nil)!
    ctx.drawRadialGradient(glow, startCenter: CGPoint(x: 512, y: 520), startRadius: 0,
                           endCenter: CGPoint(x: 512, y: 520), endRadius: 420, options: [])

    // Varios emuladores: dos teléfonos detrás, abiertos en abanico, y uno al frente
    phone(ctx, center: CGPoint(x: 352, y: 500), angle: 14,
          body: [rgb(0x1F8A57), rgb(0x146240)], front: false)
    phone(ctx, center: CGPoint(x: 672, y: 500), angle: -14,
          body: [rgb(0x1F8A57), rgb(0x146240)], front: false)
    phone(ctx, center: CGPoint(x: 512, y: 500), angle: 0,
          body: [rgb(0x6BF0A6), rgb(0x2DBE6E)], front: true)

    // Borde interior sutil
    ctx.addPath(bgPath)
    ctx.setLineWidth(4)
    ctx.setStrokeColor(rgb(0xFFFFFF, 0.08))
    ctx.strokePath()
    ctx.restoreGState()
}

func render(_ px: Int) -> Data {
    let ctx = CGContext(data: nil, width: px, height: px, bitsPerComponent: 8, bytesPerRow: 0,
                        space: CGColorSpace(name: CGColorSpace.sRGB)!,
                        bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
    ctx.interpolationQuality = .high
    ctx.setAllowsAntialiasing(true)
    ctx.scaleBy(x: CGFloat(px) / 1024, y: CGFloat(px) / 1024)
    drawIcon(ctx)
    let rep = NSBitmapImageRep(cgImage: ctx.makeImage()!)
    return rep.representation(using: .png, properties: [:])!
}

let iconset = URL(fileURLWithPath: args[1])
try? FileManager.default.removeItem(at: iconset)
try! FileManager.default.createDirectory(at: iconset, withIntermediateDirectories: true)
for base in [16, 32, 128, 256, 512] {
    try! render(base).write(to: iconset.appendingPathComponent("icon_\(base)x\(base).png"))
    try! render(base * 2).write(to: iconset.appendingPathComponent("icon_\(base)x\(base)@2x.png"))
}
if args.count >= 3 {
    try! render(1024).write(to: URL(fileURLWithPath: args[2]))
}
