# Page fitting in horizontal and paged modes

At zoom 1 (100%), horizontal continuous, horizontal page snap, vertical page snap,
and single-page modes fit the entire page within the actual reader viewport.
The viewer uses the space left after reader controls and thumbnails, not the
physical screen size. Width and Height policies are constrained in these modes.
Vertical continuous Width retains its original full-width scrolling behavior.
Custom is intentionally unchanged and may exceed the viewport.

The fit is computed before applying zoom, so zooming still allows content to
exceed the viewport. Placeholder, full render, preview and prefetch sizing share
the same policy. Switching scrolling axis or page mode retains the current page
rather than reusing an offset from the previous layout.

Catalog automatically selects Fit page while Horizontal or Snap is selected.
The previous vertical fit preference is restored when both are disabled.

## Verify on a device
- Large document: toggle Horizontal and Snap independently and together at 100%.
- Verify the full top and bottom of the page remain visible with Tools shown/hidden.
- Navigate to a later page, change modes, check the page number and top of page.
- Test RTL, portrait/landscape, thumbnails, tiles on/off, double tap and pinch.
- Zoom above 100% and return to 100%; verify the page returns to fitted size.

The layout helper was compiled and tested independently on JVM across 180,000
combinations. Compose integration and device behavior still require native builds.
