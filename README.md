# TU-95 workspace

The local reference is the supplied FreeOnlineGames Flash movie. Its stage is
670 × 450 pixels at 24 fps, and its file header declares SWF version 9.

## Browser preview

1. Place the original SWF at `reference/game.swf`.
2. Run `node preview.mjs`.
3. Open [the local preview](http://127.0.0.1:8765/). The page loads Ruffle from
   unpkg and serves the movie from localhost.

The preview fills a 960 × 540 viewport when space allows and scales down at
16:9 on narrower windows. Ruffle stretches the original stage to fill the
viewport without letterboxing. The original SWF retains its native dimensions.

Open [the title prototype](http://127.0.0.1:8765/remaster) to play
`reference/title-remaster.swf`. The prototype replaces bitmap 272, which the
title and tutorial screens share. The source artwork is `reference/title-art.png`.
`reference/title-slot.png` is sized for the original bitmap slot so the
16:9 preview displays the replacement in its intended proportions.

The presentation pass makes frame bitmap 213 transparent and sets the stage
background to navy. Button transitions use the original black wipe. Rebuild it from
the title-only copy with
`node polish-transitions.mjs reference/title-before-polish.swf reference/title-remaster.swf`.

Open [the vector aircraft build](http://127.0.0.1:8765/aircraft) to test the
aircraft remaster. It uses the selected artwork for the regular side poses
and native vectors for the alternate poses. Build it from the presentation pass
with JDK 25 and the JPEXS image export.

```powershell
java VectorAircraft.java reference/title-remaster.swf reference/decompiled/images reference/vector-aircraft.swf reference/tu95-selected-aircraft.png assets/aircraft/tu95-side-game-hd.png reference/tu95-roll-views.png reference/tu95-bank-views.png reference/tu95-hd-roll-poses
node install-generated-roll.mjs
$classes = Join-Path ([IO.Path]::GetTempPath()) ('tu95-airport-' + [guid]::NewGuid())
javac -d $classes VectorAircraft.java InstallAirportImage.java CockpitGauges.java CockpitRadar.java CockpitTutorial.java CockpitFlaps.java CockpitHudPolish.java RefuelingArt.java StormArt.java CountermeasureArt.java ParatrooperArt.java TargetAirfieldArt.java AlternateAircraftArt.java ReviewGeneratedRoll.java
java -cp $classes InstallAirportImage
```

## Export the optimized 960 × 540 SWF

Build the game artwork first, then run the release optimizer with the local
FFDec installation. It removes unreferenced bitmap definitions, shares identical
aircraft pose images, and compresses selected textures while retaining their
original dimensions and transparency.

```powershell
node resize-stage.mjs
$ffdec = 'C:/Program Files (x86)/FFDec'
$classes = Join-Path ([IO.Path]::GetTempPath()) ('tu95-release-' + [guid]::NewGuid())
javac -cp "$ffdec/ffdec.jar;$ffdec/lib/*" -d $classes *.java tools/OptimizeSwf.java
java -cp "$classes;$ffdec/ffdec.jar;$ffdec/lib/*" OptimizeSwf reference/TU-95-960x540.swf reference/TU-95-960x540.swf
```

The selected silver artwork is fitted to the visible dimensions of the 48
regular side-view poses and encoded as eight shared lossless images at three
times the original pixel density. The bitmap fills scale down to the original
game coordinates. The installer replaces the 73 stall-roll drawings with the
generated roll preview poses while retaining the game timeline. The first
10 alternate poses use the same silver aircraft artwork registered to the
original frames. The 29 tumble poses reuse the remastered side and roll art.
The original frames guide their position and angle. Run
`node review-effects.mjs touchdown` for the standalone
[ground impact preview](http://127.0.0.1:8765/touchdown).

Run `node review-roll.mjs` to extract the actual roll frames into a looping
[review preview](http://127.0.0.1:8765/roll). The gameplay SWF retains its
original stall conditions and frame actions.

The [generated sprite test](http://127.0.0.1:8765/roll-generated) previews
one complete ImageGen roll with 16 poses, using native pixels, proportional
Flash scaling, and a shared fuselage axis. Three dedicated top views make
the upper side of the roll readable. Rebuild the test with JDK 25,
`reference/tu95-full-roll-sheet.png`, and `reference/tu95-roll-dorsal.png`.

```powershell
$classes = Join-Path ([IO.Path]::GetTempPath()) ('tu95-review-' + [guid]::NewGuid())
javac -d $classes VectorAircraft.java ReviewGeneratedRoll.java
java -cp $classes ReviewGeneratedRoll
```

Git ignores the reference SWF and any other files placed in `reference/`.
The supplied file has SHA-256
`dadac8cd813f3bb7bf3b93160eae7e1e8d9ed744ce0efe000cc208c0a17ec7f0`.

## Starting airport layer map

The opening takeoff scene uses root timeline frame 20. At 960 × 540 in
`/aircraft`, the top of the pavement and the parked wheel contact line are
both around Y 406, measured from the top of the game viewport. The visible
pavement toe is around Y 416. Use these as screenshot references and the
original SWF placements as the source for exact alignment.

| Visible layer | SWF artwork and placement |
| --- | --- |
| Runway, main hangars, fence and parked service vehicles | Bitmap 537 (2200 × 246) in shape 538. Both `Airport` (sprite 539) and `Airport2` (sprite 540) use that shape. The first mission moves `Airport` to X 100000 on load, so the starting strip is `Airport2`. |
| Foreground grass | Gradient-filled shape 533 in frame 1 of sprite 536, placed as `ground`. The clip tests its actual shape against the aircraft. Shapes 534 and 535 provide other ground looks on the same sprite timeline. |
| Distant hills and low clouds | Bitmaps 80 (670 × 105) and 81 (346 × 156) in shape 82, under sprite 83 in background sprite 90. Bitmap 81 also appears in shape 557 under sprite 558. |

For the runway art pass, use bitmap 537 as the registration template. Match
its runway surface, ends and transparent footprint. The first mission checks
both airport instances during ground contact, so verify takeoff and landing
after the bitmap replacement. Preserve the existing contour of `ground`
when changing its finish.

The pavement and grass use one image, `assets/airport/runway-and-grass.png`.
The installer fits the pavement within the original strip and places the grass
over the exact outline of ground shape 533. The image follows the existing
movement of each layer.

The main hangar image, `assets/airport/main-hangar.png`, covers the two
matching glass facades on the airport strip. Both instances use the same
image and follow the existing airport placements.

The control tower uses `assets/airport/control-tower.png` in the shared
tower sprite. The installer fits it to the original footprint within the
184 × 264 sprite slot and keeps the separate beacon animation.

The distant hills and clouds use `assets/airport/distant-hills.png` and
`assets/airport/cloud.png`. The installer uses the supplied `reference/game.swf`
for the original fill coordinates, embeds the images at twice the source
bitmap density, and blends the hill tile's horizontal edges.

The broadleaf and pine trees use `assets/airport/foreground-tree.png` and
`assets/airport/foreground-pine.png`. The installer fits both images to their
original slots, including the trunk bases, and updates the shared fills for
single trees, pairs, and mixed groves.

The service building's access road reuses the generated runway asphalt. The
installer uses export `reference/decompiled/images/541.png` to retain the
original bend, lane markings, and transparency.

The tug, baggage cart, utility truck, and boarding stairs share
`assets/airport/service-vehicles.png`. The stairs use the same cell for their
parked and animated placements. The installer uses the original airport strip
export `reference/decompiled/images/537.png` to restore the fence behind the
parked props.

The scrolling terrain clip uses `assets/airport/river-water.jpg` for the river
and `assets/airport/dirt-track.jpg` for both track variants. The tracks use
different earth tones and wheel marks that follow the bend. All three fills
retain their original curves with feathered edges.

The landing gear uses `assets/aircraft/landing-wheel.png` for the nose and main
tires, as well as the detached wheel. The installer draws the struts and
fits the tires in the original gear sprite coordinates so the contact line
and retraction frames stay aligned.

The speed and altitude gauges use matte dial faces, crisp tick marks, amber
needle tips, and high-contrast numeric readouts. Their original timelines and
live value bindings drive the updated artwork.

The radar uses a matte green display with a fixed grid and refreshed aircraft,
airport, and landing markers. The original marker positions, clipping, and
tracking logic drive the new display.

The two smaller instruments match the matte faces of the main gauges. The
small dial needle and the moving flight-path guides use their original pivots,
mask, and animation frames.

The tutorial card uses a matte panel, a two-frame instructor portrait at
`assets/cockpit/instructor.png`, and refreshed captions and arrow keys. The
caption wording and tutorial timeline come from the original game.

The generated left cockpit housing is registered to the original panel in
`assets/cockpit/housing.png`. The flap indicator reuses one frame behind the
Take Off, Normal, and Land diagrams and keeps the original state selection.
