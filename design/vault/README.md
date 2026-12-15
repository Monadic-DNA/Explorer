# Vault visual system for Explorer

Source: [Monadic-DNA/Vault](https://github.com/Monadic-DNA/Vault/tree/58c9f56f8be5b091dddd002d0e422d2a96f3a931/ios/monadicVault/monadicVault), revision `58c9f56f8be5b091dddd002d0e422d2a96f3a931`.

The native Explorer apps reuse Vault's original geometric brand mark, wordmark, vault, discovery cards and star SVGs, Space Grotesk and EB Garamond fonts, and color assets. `source.json` records each original asset path and checksum. Font licenses are included under `fonts/` (SIL Open Font License 1.1). The artwork remains Monadic DNA branding.

Both apps follow Vault's light canvas, charcoal brand panels and buttons, rounded capsules, 40-point result cards, Space Grotesk body/headings and Garamond trait titles. Raw color definitions preserve Vault's Display P3/sRGB color spaces and appearance variants. Like Vault, the app uses a light appearance with dark branded panels. Font sizes scale with the device's accessibility settings. Decorative art is hidden from screen readers; the wordmark has a spoken label.

Trait classification still comes from `explorer-core` (`preview_category`). Health-related results use Vault's green palette, sleep/energy yellow, body composition blue, and other findings purple. Colors indicate subject matter, never severity or medical advice. No artwork implies a result that the shared core has not calculated.

Run `python3 scripts/draw-discoveries.py` from the repository root to regenerate the illustrated medallions and the owl poses and accessories. The original sleeping owl in `art/home-owl.svg` supplies the shared outlines.
Run `python3 scripts/draw-story.py` to regenerate the twelve original SVG scenes for My DNA Story. The sync script renders them at 960 pixels for both phones. The app picks a bundled scene by trait name on the device.

The web app uses the original story SVGs and fonts under `public/vault`. The same sync command updates those copies and their font licenses.

Run `python3 scripts/sync-vault-design.py` from any directory after updating the canonical files here (requires Inkscape). It regenerates Android colors, fonts and PNG resources and iOS asset catalogs and fonts. PNGs are rendered directly from the untouched SVG originals at 216 pixels for small Home illustrations, 360 for medallions, 640 for owl layers and 1,000 for other artwork to support both native asset pipelines without SVG runtime dependencies. Commit the generated resources so application builds require neither Inkscape nor the Vault checkout.

### Discovery cards

The optional QR code contains only the public website URL. Run `qrencode -t SVG -o design/vault/art/share-qr.svg https://monadicdna.com` from the repository root to recreate it. The sync script renders it at 198 pixels, six pixels per module including the quiet zone. Both apps use the same asset and render the preview at 1080 × 1350 pixels.

The shared core builds the card text from a limited set of fields. Just for fun uses a playful caption and can include the exact trait name on request. My discovery and The science require consent to include a personal finding. Switching formats or reopening the preview clears that consent. The science adds the evidence label and available study statistics. The QR code never includes those details.
