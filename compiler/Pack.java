import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;

import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.*;

/**
 * Builds a single-page atlas and verifies reconstructed frames against the input images.
 *
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
public class Pack {
    static void header(DataOutputStream out, int w, int h, int count, boolean oneShot, int density) throws IOException {
        out.writeInt(-2); // version 2. Older index files start with positive width.
        out.writeBoolean(oneShot);
        out.writeInt(density);
        out.writeInt(w);
        out.writeInt(h);
        out.writeInt(count);
    }

    static int density(String folder) {
        for (String q : folder.split("-")) {
            switch (q) {
                case "nodpi": return 0;
                case "ldpi": return 120;
                case "mdpi": return 160;
                case "tvdpi": return 213;
                case "hdpi": return 240;
                case "xhdpi": return 320;
                case "xxhdpi": return 480;
                case "xxxhdpi": return 640;
                default: if (q.matches("[0-9]+dpi")) return Integer.parseInt(q.substring(0,q.length()-3));
            }
        }
        return 160;
    }

    static class Frame {
        int duration;
        int[] pixels;
        Rectangle crop, slot;
    }

    static void crop(Frame f, int w, int h) {
        int left = w, right = 0, top = h, bottom = 0;
        for (int k = 0; k < f.pixels.length; k++) {
            if ((f.pixels[k] >>> 24) == 0) {
                f.pixels[k] = 0;
                continue;
            }
            left = Math.min(left, k % w);
            top = Math.min(top, k / w);
            right = Math.max(right, k % w + 1);
            bottom = k / w + 1;
        }
        f.crop = bottom == 0 ? new Rectangle() : new Rectangle(left, top, right - left, bottom - top);
    }

    enum Strategy {
        PERFORMANCE(1), BALANCED(4), MEMORY(12);

        final int limit;
        Strategy(int limit) { this.limit = limit; }

        static int budget(Element animation, String override) {
            String value = override != null ? override :
                    animation.getAttributeNS("http://schemas.android.com/apk/res-auto", "xframeStrategy");
            if (value.isEmpty() && override == null) return Integer.getInteger("pieces", MEMORY.limit);
            try {
                return valueOf(value.toUpperCase(Locale.ROOT)).limit;
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Unknown atlas strategy: " + value, e);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if ((args.length != 4 && args.length != 5) || !args[3].matches("[a-zA-Z0-9_]+")) {
            throw new IllegalArgumentException("Usage: Pack <animation.xml> <png-dir> <output-dir> <name> [performance|balanced|memory]");
        }
        File output = new File(args[2]);
        if (!output.isDirectory() && !output.mkdirs()) throw new IOException("Cannot create " + output);
        pack(new File(args[0]), new File(args[1]), output, args[3], false, args.length == 5 ? args[4] : null);
    }

    static void pack(File xml, File images, File output, String name, boolean compactOnly) throws Exception {
        pack(xml, images, output, name, compactOnly, null);
    }

    static void pack(File xml, File images, File output, String name, boolean compactOnly,
                     String strategy) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Element animation = factory.newDocumentBuilder().parse(xml).getDocumentElement();
        String android = "http://schemas.android.com/apk/res/android";
        boolean oneShot = Boolean.parseBoolean(animation.getAttributeNS(android, "oneshot"));
        if (!"animation-list".equals(animation.getTagName())) {
            throw new IOException("Expected animation-list");
        }
        int pieces = Strategy.budget(animation, strategy);
        NodeList items = animation.getElementsByTagName("item");
        if (items.getLength() == 0) throw new IOException("Empty animation: " + xml);
        List<Frame> all = new ArrayList<>(), unique = new ArrayList<>();
        int w = 0, h = 0;
        for (int i = 0; i < items.getLength(); i++) {
            Element e = (Element) items.item(i);
            String ref = e.getAttributeNS(android,"drawable");
            if (!ref.matches("@drawable/[a-zA-Z0-9_]+")) throw new IOException("Unsupported frame: " + ref);
            String file = ref.substring("@drawable/".length());
            BufferedImage im = ImageIO.read(new File(images, file + ".png"));
            if (im == null) throw new IOException("Invalid PNG: " + file);
            if (i == 0) {
                w = im.getWidth();
                h = im.getHeight();
            }
            if (w != im.getWidth() || h != im.getHeight())
                throw new IOException("Inconsistent frame dimensions");
            Frame f = new Frame();
            f.duration = Integer.parseInt(e.getAttributeNS(android,"duration"));
            if (f.duration <= 0) throw new IOException("Non-positive duration: " + file);
            f.pixels = im.getRGB(0, 0, w, h, null, 0, w);
            crop(f, w, h);
            Rectangle crop = f.crop;
            f.slot = new Rectangle(0, 0, crop.width + 2, crop.height + 2);
            for (Frame other : unique)
                if (Arrays.equals(f.pixels, other.pixels)) {
                    f.slot = other.slot;
                    break;
                }
            if (unique.stream().noneMatch(other -> other.slot == f.slot)) unique.add(f);
            all.add(f);
        }
        if (pieces < 1 || pieces > 4096) throw new IllegalArgumentException("Invalid pieces limit");
        int density = density(images.getName());
        Compact.write(output, name, all, w, h, pieces, oneShot, density);
        if (compactOnly) return;
        // Try shelf widths and keep the smallest page that fits the 2048px cap.
        unique.sort(Comparator.comparingInt((Frame f) -> f.slot.height).reversed());
        int best = Integer.MAX_VALUE, width = 0, height = 0;
        for (int limit = 512; limit <= 2048; limit += 4) {
            int x = 0, y = 0, bottom = 0, right = 0;
            for (Frame f : unique) {
                if (x + f.slot.width > limit) {
                    x = 0;
                    y = bottom;
                }
                x += f.slot.width;
                right = Math.max(right, x);
                bottom = Math.max(bottom, y + f.slot.height);
            }
            if (right > limit || bottom > 2048 || right * bottom >= best) continue;
            width = right;
            height = bottom;
            best = right * bottom;
            x = 0;
            y = 0;
            bottom = 0;
            for (Frame f : unique) {
                if (x + f.slot.width > limit) {
                    x = 0;
                    y = bottom;
                }
                f.slot.setLocation(x + 1, y + 1);
                x += f.slot.width;
                bottom = Math.max(bottom, y + f.slot.height);
            }
        }
        if (width == 0) throw new IOException("No single-page shelf layout");
        BufferedImage page = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (Frame f : unique) {
            Rectangle c = f.crop;
            if (!c.isEmpty())
                page.setRGB(f.slot.x, f.slot.y, c.width, c.height, f.pixels, c.y * w + c.x, w);
        }
        File png = new File(output, name + ".png");
        ImageIO.write(page, "png", png);
        page = ImageIO.read(png);
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(new File(output, name + ".idx")))) {
            header(out, w, h, all.size(), oneShot, density);
            for (Frame f : all) {
                Rectangle c = f.crop;
                int[] restored = new int[w * h];
                if (!c.isEmpty())
                    page.getRGB(f.slot.x, f.slot.y, c.width, c.height, restored, c.y * w + c.x, w);
                if (!Arrays.equals(restored, f.pixels)) throw new AssertionError("Frame mismatch");
                out.writeInt(1);
                for (int v : new int[]{f.slot.x, f.slot.y, c.width, c.height, c.x, c.y, f.duration})
                    out.writeInt(v);
            }
        }
        System.out.printf("%s %dx%d, %d slots, %d verified frames%n", name, width, height, unique.size(), all.size());
    }
}
