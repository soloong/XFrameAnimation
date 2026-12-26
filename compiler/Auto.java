import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * Compares packing, memory, frame timing and draw costs to select a build-time representation.
 *
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
final class Auto {
    private static final int MIB = 1024 * 1024;
    private static final int RESIDENT_FRAMES = 5; // cache, current decode and reusable bitmaps

    private static java.awt.Dimension size(File png) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(png)) {
            ImageReader reader = ImageIO.getImageReadersByFormatName("png").next();
            try {
                reader.setInput(in);
                return new java.awt.Dimension(reader.getWidth(0), reader.getHeight(0));
            } finally {
                reader.dispose();
            }
        }
    }

    private static String inspect(Path index, StringBuilder report) throws IOException {
        Path page = index.resolveSibling(index.getFileName().toString().replace(".idx", ".png"));
        java.awt.Dimension size = size(page.toFile());
        long pagePixels = (long)size.width * size.height;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(index)))) {
            if (in.readInt() != -2) throw new IOException("Unexpected index version");
            in.readBoolean();
            int dpi = in.readInt(), width = in.readInt(), height = in.readInt(), count = in.readInt();
            int calls = 0, peak = 0;
            long duration = 0;
            for (int i = 0; i < count; i++) {
                int parts = in.readInt();
                calls += parts;
                peak = Math.max(peak, parts);
                for (int j = 0; j < parts * 6; j++) in.readInt();
                duration += in.readInt();
            }
            long frame = (long)width * height;
            long lazy = RESIDENT_FRAMES * frame * 4;
            long atlas = pagePixels * 4;
            report.append(String.format(Locale.ROOT,
                    " [%ddpi %dx%d frames=%d ms=%d lazyEst=%d atlas=%d draws=%.2f/%d]",
                    dpi, width, height, count, duration, lazy, atlas, (double)calls / count, peak));
            if (atlas > 3 * MIB || atlas > 2 * lazy) return "memory budget";
            if (pagePixels * 2 > frame * count) return "low packing savings";
            if (calls > count * 6 || peak > 12) return "draw budget";
            if (duration > 125L * count || frame * count * 1000 < 250000L * duration)
                return "low decode pressure";
            return null;
        }
    }

    static boolean select(File xml, List<File> frames, File assets, String key, List<String> report)
            throws Exception {
        StringBuilder stats = new StringBuilder();
        Set<File> unique = new LinkedHashSet<>(frames);
        String reason = null;
        long source = 0;
        if (frames.size() < 6 || unique.size() <= 2) reason = "short or cacheable sequence";
        else {
            java.awt.Dimension first = size(frames.get(0));
            long area = (long)first.width * first.height;
            if (area > 16L * MIB / frames.size()) reason = "compiler pixel budget";
            for (File f : unique) {
                if (reason != null) break;
                source += f.length();
                if (!first.equals(size(f))) reason = "inconsistent frames";
            }
        }
        if (reason == null) {
            Path tmp = Files.createTempDirectory(assets.getParentFile().getParentFile().toPath(), "candidate-");
            try {
                Pack.pack(xml, frames.get(0).getParentFile(), tmp.toFile(), key, true);
                long bytes = 0;
                List<Path> files = new ArrayList<>();
                try (Stream<Path> paths = Files.walk(tmp)) {
                    paths.filter(Files::isRegularFile).sorted().forEach(files::add);
                }
                for (Path file : files) {
                    String name = file.getFileName().toString();
                    if (name.endsWith("_compact.idx")) {
                        String rejected = inspect(file, stats);
                        if (reason == null) reason = rejected;
                    }
                    if (name.endsWith("_compact.idx") || name.endsWith("_compact.png"))
                        bytes += Files.size(file);
                }
                stats.append(" sourceBytes=").append(source).append(" atlasFiles=").append(bytes);
                if (reason == null && bytes - source > 384 * 1024) reason = "package growth";
                if (reason == null) for (Path file : files) {
                    Path dest = assets.toPath().resolve(tmp.relativize(file));
                    Files.createDirectories(dest.getParent());
                    Files.move(file, dest, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (Compact.PageOverflow e) {
                reason = "no single-page layout";
            } finally {
                try (Stream<Path> paths = Files.walk(tmp)) {
                    for (Path p : paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new))
                        Files.delete(p);
                }
            }
        }
        report.add(key + (reason == null ? " atlas: high decode pressure, budgets met" : " lazy: " + reason) + stats);
        return reason == null;
    }
}
