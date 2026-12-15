# Decision 0004: Visible rendering takes priority over prefetching

## Context

The Android framework renderer serializes access to pages. Starting every prefetch directly on a
dispatcher makes renderer-lock acquisition depend on timing: a speculative page can delay the page
the reader is actually looking at. On a fast scroll, work for the old viewport can also continue
after it has lost all value.

## Decision

- Give each opened document one scheduler worker and a priority queue.
- A visible consumer is priority zero; queued prefetches run only after all visible consumers.
- Build the prefetch window in forward order, then backward order, so the next page wins ties.
- Replace the complete prefetch window whenever page, zoom, viewport, or layout metrics change.
- Cancel a removed prefetch even when it is currently rendering; never cancel a render that still
  has a visible consumer.
- Keep bitmap caching and in-flight deduplication inside the same scheduler.

## Consequences

Fast scrolling no longer lets stale speculative work block a newly visible page. A page that moves
from prefetch to visible shares its request whenever it is already the active renderer work, while
queued requests are promoted ahead of lower-priority work. This design remains whole-page
rendering; low-resolution previews and tile rendering require separate APIs and benchmarks before
they can be added.
