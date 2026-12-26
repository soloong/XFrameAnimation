import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Finds pixel-identical rectangular regions that adjacent frames can reuse.
 *
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
final class Shared {
    // Histogram of consecutive equal pixels. The monotonic stack finds the largest
    // common rectangle in linear time, including transparent gaps inside lettering.
    static Rectangle common(int[] a, int[] b, int stride, Rectangle bounds) {
        int[] heights = new int[bounds.width + 1], stack = new int[heights.length];
        // Only score rectangles that contain visible pixels. Otherwise a large
        // transparent corner can hide the actual static content.
        int pitch = bounds.width + 1, score = 0;
        int[] visible = new int[pitch * (bounds.height + 1)];
        Rectangle best = new Rectangle();
        for (int y = bounds.y; y < bounds.y + bounds.height; y++) {
            int top = -1, row = (y - bounds.y + 1) * pitch;
            for (int x = 0; x <= bounds.width; x++) {
                if (x < bounds.width) {
                    int k = y * stride + bounds.x + x;
                    visible[row + x + 1] = visible[row + x] + visible[row - pitch + x + 1]
                            - visible[row - pitch + x] + (a[k] == 0 ? 0 : 1);
                    heights[x] = a[k] == b[k] ? heights[x] + 1 : 0;
                }
                while (top >= 0 && heights[stack[top]] > heights[x]) {
                    int h = heights[stack[top--]];
                    int left = top < 0 ? 0 : stack[top] + 1;
                    int above = row - h * pitch;
                    int count = visible[row + x] - visible[row + left]
                            - visible[above + x] + visible[above + left];
                    if (count > score) {
                        score = count;
                        best.setBounds(bounds.x + left, y + 1 - h, x - left, h);
                    }
                }
                stack[++top] = x;
            }
        }
        return trim(a, stride, best.x, best.y, best.width, best.height);
    }

    static Rectangle trim(int[] pixels, int stride, int x, int y, int w, int h) {
        int l = x + w, r = x, t = y + h, b = y;
        for (int j = y; j < y + h; j++)
            for (int i = x; i < x + w; i++)
                if (pixels[j * stride + i] != 0) {
                    l = Math.min(l, i);
                    r = Math.max(r, i + 1);
                    t = Math.min(t, j);
                    b = j + 1;
                }
        return new Rectangle(l, t, r - l, b - t);
    }

    static List<Rectangle> replace(List<Rectangle> parts, Rectangle outer, Rectangle shared,
                                   int[] pixels, int stride) {
        List<Rectangle> result = new ArrayList<>(parts);
        result.remove(outer);
        int right = shared.x + shared.width, bottom = shared.y + shared.height;
        Rectangle[] edges = {
            trim(pixels, stride, outer.x, outer.y, outer.width, shared.y - outer.y),
            trim(pixels, stride, outer.x, bottom, outer.width, outer.y + outer.height - bottom),
            trim(pixels, stride, outer.x, shared.y, shared.x - outer.x, shared.height),
            trim(pixels, stride, right, shared.y, outer.x + outer.width - right, shared.height)
        };
        for (Rectangle edge : edges) if (!edge.isEmpty()) result.add(edge);
        result.add(shared);
        return result;
    }

    static int cost(List<Rectangle> parts) {
        int sum = 0;
        for (Rectangle r : parts) sum += Compact.cost(r);
        return sum;
    }

    static List<List<Rectangle>> plan(List<Pack.Frame> frames, List<List<Rectangle>> base, int stride, int max) {
        List<List<Rectangle>> out = new ArrayList<>(base);
        int start = 0;
        for (int i = 1; i < frames.size(); i++) {
            int[] a = frames.get(i - 1).pixels, b = frames.get(i).pixels;
            if (Arrays.equals(a, b)) continue;
            List<Rectangle> prev = out.get(i - 1), next = base.get(i);
            int best = 0;
            for (Rectangle p : prev) for (Rectangle q : next) {
                Rectangle overlap = p.intersection(q);
                if (overlap.isEmpty() || overlap.width * overlap.height < 512) continue;
                Rectangle shared = common(a, b, stride, overlap);
                if (shared.isEmpty() || shared.width * shared.height < 512 ||
                        (shared.equals(p) && shared.equals(q))) continue;
                List<Rectangle> left = replace(prev, p, shared, a, stride);
                List<Rectangle> right = replace(next, q, shared, b, stride);
                if (left.size() > max || right.size() > max) continue;
                int extra = (left.size() - prev.size()) * (i - start) + right.size() - next.size();
                int gain = cost(prev) + cost(next) - cost(left) - cost(right)
                        + Compact.cost(shared) - extra * Compact.DRAW_COST;
                if (gain <= best) continue;
                best = gain;
                for (int j = start; j < i; j++) out.set(j, left);
                out.set(i, right);
            }
            start = i;
        }
        for (int j = start + 1; j < frames.size(); j++) out.set(j, out.get(start));
        return out;
    }
}
