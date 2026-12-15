# Vault visual system for Explorer

Source: [Monadic-DNA/Vault](https://github.com/Monadic-DNA/Vault/tree/58c9f56f8be5b091dddd002d0e422d2a96f3a931/ios/monadicVault/monadicVault), revision `58c9f56f8be5b091dddd002d0e422d2a96f3a931`.

The native Explorer apps reuse Vault's original geometric brand mark, wordmark, vault, discovery cards and star SVGs, Space Grotesk and EB Garamond fonts, and color assets. `source.json` records each original asset path and checksum. Font licenses are included under `fonts/` (SIL Open Font License 1.1). The artwork remains Monadic DNA branding.

Both apps follow Vault's light canvas, charcoal brand panels and buttons, rounded capsules, 40-point result cards, Space Grotesk body/headings and Garamond trait titles. Raw color definitions preserve Vault's Display P3/sRGB color spaces and appearance variants. Like Vault, the app uses a light appearance with dark branded panels. Font sizes scale with the device's accessibility settings. Decorative art is hidden from screen readers; the wordmark has a spoken label.

Trait classification still comes from `explorer-core` (`preview_category`). Health-related results use Vault's green palette, sleep/energy yellow, body composition blue, and other findings purple. Colors indicate subject matter, never severity or medical advice. No artwork implies a result that the shared core has not calculated.

Run `python3 scripts/draw-discoveries.py` from the repository root to regenerate the illustrated medallions and the nucleotide poses and accessories. Mobile combines the face, seasonal accessory and hands at runtime. The shared drawing functions live in `scripts/draw-nucleotide.py`.
Run `python3 scripts/draw-story.py` to regenerate the twelve original SVG scenes for My DNA Story. The sync script renders them at 960 pixels for both phones. The app picks a bundled scene by trait name on the device.

Run `python3 scripts/draw-story.py --web` to regenerate the waving nucleotide and all twelve web scenes in `public/vault`. The web generator uses the same scenery and props as mobile. The sync command runs it automatically and copies the fonts and licenses.

Run `python3 scripts/sync-vault-design.py` from any directory after updating the canonical files here (requires Inkscape). It regenerates Android colors, fonts and PNG resources and iOS asset catalogs and fonts. PNGs are rendered directly from the untouched SVG originals at 216 pixels for small Home illustrations, 360 for medallions, 640 for nucleotide layers and 1,000 for other artwork to support both native asset pipelines without SVG runtime dependencies. Commit the generated resources so application builds require neither Inkscape nor the Vault checkout.

### Discovery cards

The optional QR code contains only the public website URL. Run `qrencode -t SVG -o design/vault/art/share-qr.svg https://monadicdna.com` from the repository root to recreate it. The sync script renders it at 198 pixels, six pixels per module including the quiet zone. Both apps use the same asset and render the preview at 1080 × 1350 pixels.

The shared core builds the card text from a limited set of fields. Just for fun uses a playful caption and can include the exact trait name on request. My discovery and The science require consent to include a personal finding. Switching formats or reopening the preview clears that consent. The science adds the evidence label and available study statistics. The QR code never includes those details.

### Adorable Nucleotide concept

Run `python3 scripts/draw-nucleotide.py` from the repository root to reproduce [the waving nucleotide](concepts/adorable-nucleotide.svg). The generator uses the Python standard library to construct the character, orbit, stars and foliage from SVG paths and ellipses. AI assisted in writing the drawing code. The generator uses no image model, external artwork or network access.

Home and the matching screen use the waving design. Android and iOS use the same character with day and night poses, seasonal accessories and props. To reproduce the 1600-pixel preview, run `inkscape design/vault/concepts/adorable-nucleotide.svg -w 1600 -o /tmp/adorable-nucleotide.png`.
