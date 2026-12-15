package io.github.ahmadrahahleh.pdf.compose

/** Direction used for continuous scrolling and paged navigation. */
public enum class PdfScrollDirection {
    Vertical,
    Horizontal,
}

/** Reading order for horizontal page movement and navigation components. */
public enum class PdfReadingDirection {
    /** Follows the surrounding Compose layout direction. */
    Auto,

    /** Page one is at the visual start of a left-to-right reader. */
    LeftToRight,

    /** Page one is at the visual start of a right-to-left reader. */
    RightToLeft,
}

/** Arrangement of pages in the viewer. */
public enum class PdfPageMode {
    /** A lazy list of pages that may be scrolled freely. */
    Continuous,

    /** One page occupies the viewport at a time. */
    SinglePage,

    /** A paged viewport that settles on an adjacent page after a fling. */
    PageSnap,
}

/** The unzoomed scale policy used to size each page in its viewport. */
public enum class PdfPageFit {
    /** Fit width in vertical continuous reading; fit inside the viewport in constrained modes. */
    Width,
    /** Fit height, also respecting viewport width in horizontal or paged reading. */
    Height,
    /** Fit the entire page inside the viewport. */
    Page,
    /** Explicit width multiplier; can intentionally exceed the viewport at 100%. */
    Custom,
}
