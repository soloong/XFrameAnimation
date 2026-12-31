import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;

import javax.imageio.ImageIO;

/**
 * Partitions frames into visible regions and packs them with padding for bilinear filtering.
 *
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
final class Compact {
    static final class PageOverflow extends IOException {
        PageOverflow() { super("No single-page layout"); }
    }
    static final int DRAW_COST = 512; // pixels per extra draw (2 KiB ARGB)

    static int cost(Rectangle r) {
        return (r.width + 2) * (r.height + 2);
    }

    // Prefix/suffix occupied bounds let us evaluate every cut in linear time.
    static final class Piece {
        final Rectangle rect;
        Rectangle first, second;
        int saving;

        Piece(Rectangle r, int[] pixels, int stride) {
            rect = r;
            Rectangle[] columns = new Rectangle[r.width], rows = new Rectangle[r.height];
            for (int y = 0; y < r.height; y++)
                for (int x = 0; x < r.width; x++) {
                    int px = x + r.x, py = y + r.y;
                    if (pixels[py * stride + px] == 0) continue;
                    if (columns[x] == null) columns[x] = new Rectangle(px, py, 1, 1);
                    else columns[x].height = py - columns[x].y + 1;
                    if (rows[y] == null) rows[y] = new Rectangle(px, py, 1, 1);
                    else rows[y].width = px - rows[y].x + 1;
                }
            consider(columns);
            consider(rows);
        }

        void consider(Rectangle[] lines) {
            Rectangle[] suffix = new Rectangle[lines.length];
            Rectangle tail = null, head = null;
            for (int i = lines.length - 1; i >= 0; i--) {
                if (lines[i] != null) tail = tail == null ? lines[i] : tail.union(lines[i]);
                suffix[i] = tail;
            }
            for (int i = 0; i + 1 < lines.length; i++) {
                if (lines[i] == null) continue;
                head = head == null ? lines[i] : head.union(lines[i]);
                Rectangle right = suffix[i + 1];
                if (right == null) break;
                int gain = cost(rect) - cost(head) - cost(right);
                if (gain > saving) {
                    saving = gain;
                    first = head;
                    second = right;
                }
            }
        }
    }

    static List<Piece> split(Pack.Frame f, int stride, int max) {
        List<Piece> parts = new ArrayList<>();
        if (f.crop.isEmpty()) return parts;
        parts.add(new Piece(f.crop, f.pixels, stride));
        while (parts.size() < max) {
            Piece best = Collections.max(parts, Comparator.comparingInt(p -> p.saving));
            if (best.saving < DRAW_COST) break; // avoid an extra draw for less than 2 KiB
            parts.remove(best);
            parts.add(new Piece(best.first, f.pixels, stride));
            parts.add(new Piece(best.second, f.pixels, stride));
        }
        return parts;
    }

    static final class Tile {
        final int w, h;
        final int[] pixels;
        int x, y;

        Tile(Rectangle r, int[] source, int stride) {
            w = r.width;
            h = r.height;
            pixels = new int[w * h];
            for (int j = 0; j < h; j++)
                System.arraycopy(source, (j + r.y) * stride + r.x, pixels, j * w, w);
        }

        @Override
        public int hashCode() {
            return 31 * (31 * w + h) + Arrays.hashCode(pixels);
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Tile)) return false;
            Tile t = (Tile) o;
            return w == t.w && h == t.h && Arrays.equals(pixels, t.pixels);
        }
    }

    static final class Region {
        final Tile tile;
        final Rectangle destination;

        Region(Tile t, Rectangle r) {
            tile = t;
            destination = r;
        }
    }

    // MaxRects: remove the intersection from every free rectangle, then prune subsets.
    static void occupy(List<Rectangle> free, Rectangle used) {
        int right = used.x + used.width, bottom = used.y + used.height;
        for (int i = free.size() - 1; i >= 0; i--) {
            Rectangle r = free.get(i);
            if (!r.intersects(used)) continue;
            free.remove(i);
            if (r.x < used.x) free.add(new Rectangle(r.x, r.y, used.x - r.x, r.height));
            if (r.y < used.y) free.add(new Rectangle(r.x, r.y, r.width, used.y - r.y));
            if (right < r.x + r.width)
                free.add(new Rectangle(right, r.y, r.x + r.width - right, r.height));
            if (bottom < r.y + r.height)
                free.add(new Rectangle(r.x, bottom, r.width, r.y + r.height - bottom));
        }
        for (int i = free.size() - 1; i >= 0; i--) {
            for (int j = 0; j < free.size(); j++)
                if (i != j && free.get(j).contains(free.get(i))) {
                    free.remove(i);
                    break;
                }
        }
    }

    static Rectangle pack(List<Tile> tiles) {
        Rectangle best = null;
        List<Rectangle> free = new ArrayList<>();
        Rectangle[] positions = new Rectangle[tiles.size()];
        for (int order = 0; order < 3; order++) {
            final int sort = order;
            tiles.sort(Comparator.comparingInt((Tile t) ->
                    sort == 0 ? t.w * t.h : sort == 1 ? Math.max(t.w, t.h) : t.h).reversed());
            for (int limit = 384; limit <= 2048; limit += 16) {
                free.clear();
                free.add(new Rectangle(0, 0, limit, 2048));
                int width = 0, height = 0, i = 0;
                for (Tile t : tiles) {
                    int w = t.w + 2, h = t.h + 2;
                    Rectangle slot = null;
                    int score = Integer.MAX_VALUE;
                    for (Rectangle r : free) {
                        int dx = r.width - w, dy = r.height - h;
                        if (dx < 0 || dy < 0) continue;
                        int s = Math.min(dx, dy) * 4096 + Math.max(dx, dy);
                        if (s < score) {
                            score = s;
                            slot = r;
                        }
                    }
                    if (slot == null) break;
                    width = Math.max(width, slot.x + w);
                    height = Math.max(height, slot.y + h);
                    if (best != null && width * height >= best.width * best.height) break;
                    Rectangle used = new Rectangle(slot.x, slot.y, w, h);
                    positions[i++] = used;
                    occupy(free, used);
                }
                if (i != tiles.size()) continue;
                best = new Rectangle(width, height);
                for (int j = 0; j < i; j++) {
                    tiles.get(j).x = positions[j].x + 1;
                    tiles.get(j).y = positions[j].y + 1;
                }
            }
        }
        return best;
    }

    static final class Layout {
        final Map<Tile, Tile> tiles = new LinkedHashMap<>();
        final List<List<Region>> table = new ArrayList<>();
        final Rectangle page;
        int calls, saved;

        Layout(List<Pack.Frame> frames, List<List<Rectangle>> plan, int w) {
            for (int i = 0; i < frames.size(); i++) {
                List<Region> regions = new ArrayList<>();
                for (Rectangle r : plan.get(i)) {
                    Tile t = new Tile(r, frames.get(i).pixels, w);
                    Tile match = tiles.putIfAbsent(t, t);
                    if (match != null) saved += cost(r);
                    regions.add(new Region(match == null ? t : match, r));
                    calls++;
                }
                table.add(regions);
            }
            page = tiles.isEmpty() ? new Rectangle(1, 1) : pack(new ArrayList<>(tiles.values()));
        }

        int area() { return page.width * page.height; }
    }

    static void write(File output, String name, List<Pack.Frame> frames, int w, int h, int max, boolean oneShot, int density) throws IOException {
        List<List<Rectangle>> base = new ArrayList<>();
        for (Pack.Frame frame : frames) {
            List<Rectangle> parts = new ArrayList<>();
            if (max == 1) {
                if (!frame.crop.isEmpty()) parts.add(frame.crop);
            } else {
                for (Piece p : split(frame, w, max)) parts.add(p.rect);
            }
            base.add(parts);
        }
        Layout layout = new Layout(frames, base, w);
        List<List<Rectangle>> shared = max == 1 ? base : Shared.plan(frames, base, w, max);
        if (!shared.equals(base)) {
            Layout candidate = new Layout(frames, shared, w);
            if (candidate.page != null && (layout.page == null ||
                    layout.area() - candidate.area() > DRAW_COST * Math.max(0, candidate.calls - layout.calls))) {
                layout = candidate;
            }
        }
        Rectangle page = layout.page;
        if (page == null) throw new PageOverflow();
        List<List<Region>> table = layout.table;
        Map<Tile, Tile> tiles = layout.tiles;
        BufferedImage image = new BufferedImage(page.width, page.height, BufferedImage.TYPE_INT_ARGB);
        for (Tile t : tiles.values()) image.setRGB(t.x, t.y, t.w, t.h, t.pixels, 0, t.w);
        File png = new File(output, name + "_compact.png");
        ImageIO.write(image, "png", png);
        image = ImageIO.read(png);
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(new File(output, name + "_compact.idx")))) {
            Pack.header(out, w, h, frames.size(), oneShot, density);
            for (int i = 0; i < frames.size(); i++) {
                int[] restored = new int[w * h];
                out.writeInt(table.get(i).size());
                for (Region region : table.get(i)) {
                    Rectangle d = region.destination;
                    Tile t = region.tile;
                    image.getRGB(t.x, t.y, t.w, t.h, restored, d.y * w + d.x, w);
                    for (int v : new int[]{t.x, t.y, t.w, t.h, d.x, d.y}) out.writeInt(v);
                }
                if (!Arrays.equals(restored, frames.get(i).pixels))
                    throw new AssertionError(name + " frame " + i);
                out.writeInt(frames.get(i).duration);
            }
        }
        System.out.printf("%s max=%d %dx%d %d bytes, draws=%d unique=%d reusedArea=%d px, verified=%d%n",
                name, max, page.width, page.height, page.width * page.height * 4, layout.calls, tiles.size(), layout.saved, frames.size());
    }
}
