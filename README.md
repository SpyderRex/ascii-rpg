# Vespertine

*The bell that eats the world.*

An open-world, turn-based dark fantasy RPG for Android, drawn entirely in animated ASCII characters. It is written in native Kotlin, with Jetpack Compose for the menus and controls.

Every dusk the Bell of Saint Vesper tolls once, and the world forgets something. Forgotten things curdle into Hollows. Five mourners refused to forget, and grief made them monsters. Each one guards a Tongue of the Bell. You are the Unrung, a voiceless revenant whose memories come back as ink tattoos. Gather the five Tongues, climb the Belfry, and decide what the world should remember.

## How it's drawn

- **3D world:** a first-person raycaster with walls of different heights (the Belfry stays visible from across the island), floor and sky casting, procedural textures, billboards, fog, lantern light, day and night, falling ash, and Dread effects.
- **3D creatures:** battle monsters are raymarched signed-distance-field sculptures, with soft-blended body parts, swaying hair and tendrils, and attack, hurt and death-dissolve animations.
- **Shape-matched characters:** each character is chosen for its *shape* using 6-region shape vectors (after Alex Harri's "ASCII characters are not pixels"), with directional and global contrast enhancement. Flat areas use a brightness ramp, and the frame's brightness range is stretched automatically.

## Getting the APK

Every push to `main` builds `Vespertine.apk`. Open **Actions**, open the latest green run, and download **vespertine-apk**.

## Code map

- `engine/` contains the renderer: `Raster.kt` (sub-pixel buffer and shape matcher), `Raycaster.kt`, `Sprites.kt`, `Sdf.kt`, and `Creatures.kt`.
- `game/` contains the game: story data, world generation, battle, and the turn and quest logic.
- `ui/` contains the Android layer: the render-thread SurfaceView, the ViewModel, the Compose screens, and save/load.
