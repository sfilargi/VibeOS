// SPDX-License-Identifier: Apache-2.0
package com.android.systemui.screenshot.scroll;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.android.systemui.screenshot.scroll.OplusLongshotStitcher.FramePixels;
import com.android.systemui.screenshot.scroll.OplusLongshotStitcher.StepResult;
import com.android.systemui.screenshot.scroll.OplusLongshotStitcher.StepStatus;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class OplusLongshotStitcherTest {

    private static final int W = 240;
    private static final int H = 480;
    private static final int STATUS_H = 24;
    private static final int NAV_H = 24;
    private static final int STICKY_HEADER_H = 36;
    private static final int STICKY_FOOTER_H = 32;
    private static final float DENSITY = 1.0f;

    /**
     * Builds a synthetic tall scrollable document with distinct textured rows (text-like bars),
     * then renders a viewport frame with fixed status bar, sticky header, scrollable body at
     * scrollY, sticky footer, and nav bar (plus an optional animated scrollbar on the right).
     */
    private static FramePixels renderFrame(
            int[] docRows,
            int docHeight,
            int scrollY,
            boolean includeStickyBars,
            int scrollbarOffset) {
        int[] px = new int[W * H];
        int bodyTop = STATUS_H + (includeStickyBars ? STICKY_HEADER_H : 0);
        int bodyBottom = H - NAV_H - (includeStickyBars ? STICKY_FOOTER_H : 0);

        for (int y = 0; y < H; y++) {
            int rowOff = y * W;
            if (y < STATUS_H) {
                fillRow(px, rowOff, 0xFF101018);
            } else if (y >= H - NAV_H) {
                fillRow(px, rowOff, 0xFF12121A);
            } else if (includeStickyBars && y < bodyTop) {
                // Sticky app bar with fixed logo pattern
                for (int x = 0; x < W; x++) {
                    px[rowOff + x] = (x > 20 && x < 90 && y > STATUS_H + 10 && y < STATUS_H + 26)
                            ? 0xFFE0E0E0 : 0xFF283548;
                }
            } else if (includeStickyBars && y >= bodyBottom) {
                // Sticky bottom nav bar
                for (int x = 0; x < W; x++) {
                    px[rowOff + x] = (x % 60 < 20) ? 0xFF556677 : 0xFF222830;
                }
            } else {
                int docY = Math.min(docHeight - 1, Math.max(0, scrollY + (y - bodyTop)));
                System.arraycopy(docRows, docY * W, px, rowOff, W);
                // Optional moving scrollbar on the far right (outside stock [0.10..0.70] band)
                if (scrollbarOffset >= 0
                        && y >= bodyTop + scrollbarOffset
                        && y < bodyTop + scrollbarOffset + 40) {
                    for (int x = W - 12; x < W - 2; x++) {
                        px[rowOff + x] = 0xFF8899AA;
                    }
                }
            }
        }
        return new FramePixels(W, H, px);
    }

    private static int[] buildSyntheticDocument(int docHeight) {
        int[] doc = new int[W * docHeight];
        for (int y = 0; y < docHeight; y++) {
            int rowOff = y * W;
            int itemIdx = y / 40;
            int inItem = y % 40;
            // Background alternates slightly per list item, with distinct horizontal "text" blocks
            // whose width and pattern vary uniquely per item so each row signature is unique.
            int bg = (itemIdx % 2 == 0) ? 0xFFF4F6FA : 0xFFEBEFF5;
            fillRow(doc, rowOff, bg);
            if (inItem == 0) {
                fillRow(doc, rowOff, 0xFFD0D6E0); // divider
            } else if (inItem >= 8 && inItem <= 16) {
                int textLen = 50 + ((itemIdx * 37) % 110);
                int accent = 0xFF202020 | (((itemIdx * 29) & 0x7f) << 16)
                        | (((itemIdx * 53) & 0x7f) << 8);
                for (int x = 24; x < Math.min(W - 24, 24 + textLen); x++) {
                    if (((x + itemIdx * 7) % 9) < 6) {
                        doc[rowOff + x] = accent;
                    }
                }
            } else if (inItem >= 22 && inItem <= 28) {
                int subLen = 40 + ((itemIdx * 59) % 100);
                for (int x = 24; x < Math.min(W - 24, 24 + subLen); x++) {
                    if (((x + itemIdx * 13) % 7) < 4) {
                        doc[rowOff + x] = 0xFF606878;
                    }
                }
            }
        }
        return doc;
    }

    private static void fillRow(int[] px, int rowOff, int color) {
        for (int x = 0; x < W; x++) {
            px[rowOff + x] = color;
        }
    }

    @Test
    public void stitchesMultiPageDocumentWithStickyHeaderFooterAndScrollbar() {
        int docH = 1200;
        int[] doc = buildSyntheticDocument(docH);
        OplusLongshotStitcher stitcher = new OplusLongshotStitcher(W, H, STATUS_H, NAV_H, DENSITY);
        List<FramePixels> accepted = new ArrayList<>();

        int[] scrollPositions = {0, 180, 360, 540};
        for (int i = 0; i < scrollPositions.length; i++) {
            FramePixels f = renderFrame(doc, docH, scrollPositions[i], true, i * 35);
            StepResult res = stitcher.addFrame(f);
            if (i == 0) {
                assertEquals(StepStatus.FIRST_FRAME, res.status);
            } else {
                assertEquals(StepStatus.STITCHED, res.status);
                assertEquals("Exact 180px scroll shift detected", 180, res.scrollAdvancePx);
            }
            accepted.add(f);
        }

        // Expected total height: frame0 (480) + 3 * 180 = 1020 px, with header once & footer once.
        assertEquals(4, stitcher.getPageCount());
        assertEquals(H + 3 * 180, stitcher.getTotalHeightPx());

        FramePixels assembled = stitcher.assembleFromFrames(accepted);
        assertEquals(H + 3 * 180, assembled.height);

        // Verify top status bar & sticky header appear at top, and nav bar appears at very bottom.
        assertEquals(0xFF101018, assembled.pixels[10 * W + 10]);
        assertEquals(0xFF283548, assembled.pixels[(STATUS_H + 4) * W + 4]);
        assertEquals(0xFF12121A, assembled.pixels[(assembled.height - 5) * W + 10]);

        // Verify scrolled document row 540+10 matches exact document pixel in the assembled output.
        int bodyTop = STATUS_H + STICKY_HEADER_H;
        int checkDocY = 550;
        int assembledY = bodyTop + checkDocY;
        assertEquals(doc[checkDocY * W + 40], assembled.pixels[assembledY * W + 40]);
    }

    @Test
    public void detectsIdenticalFrameAndSmallAdvanceAsBottom() {
        int docH = 900;
        int[] doc = buildSyntheticDocument(docH);
        OplusLongshotStitcher stitcher = new OplusLongshotStitcher(W, H, STATUS_H, NAV_H, DENSITY);

        FramePixels f0 = renderFrame(doc, docH, 0, true, 0);
        assertEquals(StepStatus.FIRST_FRAME, stitcher.addFrame(f0).status);

        // Identical frame -> IDENTICAL_NO_SCROLL (caller retries up to 3x then stops).
        FramePixels fSame = renderFrame(doc, docH, 0, true, 0);
        assertEquals(StepStatus.IDENTICAL_NO_SCROLL, stitcher.addFrame(fSame).status);

        // Tiny 6px advance (<= 10px stock threshold) -> REACHED_BOTTOM.
        FramePixels fTiny = renderFrame(doc, docH, 6, true, 2);
        StepResult tinyRes = stitcher.addFrame(fTiny);
        assertEquals(StepStatus.REACHED_BOTTOM, tinyRes.status);
    }

    @Test
    public void enforcesStockPageAndHeightLimits() {
        int docH = 4000;
        int[] doc = buildSyntheticDocument(docH);

        // Page limit test (cap at 3 pages).
        OplusLongshotStitcher pageLimited =
                new OplusLongshotStitcher(W, H, STATUS_H, NAV_H, DENSITY, 3, 20_000);
        assertEquals(StepStatus.FIRST_FRAME,
                pageLimited.addFrame(renderFrame(doc, docH, 0, false, -1)).status);
        assertEquals(StepStatus.STITCHED,
                pageLimited.addFrame(renderFrame(doc, docH, 160, false, -1)).status);
        assertEquals(StepStatus.REACHED_LIMIT,
                pageLimited.addFrame(renderFrame(doc, docH, 320, false, -1)).status);
        assertEquals(3, pageLimited.getPageCount());

        // Height limit test (cap at H + 250 = 730 px; second 160px scroll overflows and trims).
        OplusLongshotStitcher heightLimited =
                new OplusLongshotStitcher(W, H, STATUS_H, NAV_H, DENSITY, 36, H + 250);
        assertEquals(StepStatus.FIRST_FRAME,
                heightLimited.addFrame(renderFrame(doc, docH, 0, false, -1)).status);
        assertEquals(StepStatus.STITCHED,
                heightLimited.addFrame(renderFrame(doc, docH, 160, false, -1)).status);
        StepResult lim = heightLimited.addFrame(renderFrame(doc, docH, 320, false, -1));
        assertEquals(StepStatus.REACHED_LIMIT, lim.status);
        assertEquals(H + 250, lim.totalHeightPx);
    }

    @Test
    public void returnsStitchErrorOnCompletelyUnrelatedPage() {
        int[] doc1 = buildSyntheticDocument(900);
        OplusLongshotStitcher stitcher = new OplusLongshotStitcher(W, H, STATUS_H, NAV_H, DENSITY);
        assertEquals(StepStatus.FIRST_FRAME,
                stitcher.addFrame(renderFrame(doc1, 900, 0, false, -1)).status);

        // Build an unrelated high-contrast checkerboard frame with zero overlap.
        int[] unrelated = new int[W * H];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                unrelated[y * W + x] = (((x / 5) + (y / 5)) % 2 == 0) ? 0xFF000000 : 0xFFFFFFFF;
            }
        }
        StepResult res = stitcher.addFrame(new FramePixels(W, H, unrelated));
        assertEquals(StepStatus.STITCH_ERROR, res.status);
        assertTrue(stitcher.getPageCount() == 1);
    }
}
