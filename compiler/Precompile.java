import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.*;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.*;

/**
 * Transforms opted-in animation lists in a generated resource tree and reports frame removal candidates.
 *
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
public final class Precompile {
    private static final String AUTO = "http://schemas.android.com/apk/res-auto";
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";

    public static void main(String[] args) throws Exception {
        File res = new File(args[0]);
        File output = new File(args[1]);
        File assets = new File(output, "assets/xframe");
        Files.createDirectories(assets.toPath());
        Map<String,List<File>> images = new HashMap<>();
        List<File> lists = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(res.toPath(), 2)) {
            paths.map(Path::toFile).filter(File::isFile).sorted().forEach(file -> {
                if (!file.getParentFile().getName().startsWith("drawable")) return;
                String name = file.getName();
                if (name.endsWith(".xml")) lists.add(file);
                if (name.endsWith(".png")) images.computeIfAbsent(name.substring(0,name.length()-4),
                        ignored -> new ArrayList<>()).add(file);
            });
        }
        List<String> report = new ArrayList<>();
        Set<String> remove = new TreeSet<>();
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        for (File xml : lists) {
            if (!Files.readAllLines(xml.toPath()).stream().anyMatch(line -> line.contains("precompile"))) continue;
            Document doc = factory.newDocumentBuilder().parse(xml);
            Element root = doc.getDocumentElement();
            if (!"animation-list".equals(root.getTagName())) continue;
            String mode = root.getAttributeNS(AUTO, "precompile");
            if (mode.isEmpty() || mode.equals("lazy")) continue;
            boolean auto = mode.equals("auto");
            if (!auto && !mode.equals("atlas") && !mode.equals("both")) {
                throw new IOException("Bad xframe:precompile in " + xml + ": " + mode);
            }
            // Validate even when Auto decides against packing before reading any PNGs.
            Pack.Strategy.budget(root, null);
            root.removeAttributeNS(AUTO, "xframeStrategy"); // Build-only, including for older AARs.
            String name = xml.getName().replaceFirst("\\.xml$", "");
            String folder = xml.getParentFile().getName();
            boolean keep = mode.equals("both");
            NodeList items = root.getElementsByTagName("item");
            List<File> frames = new ArrayList<>();
            boolean supported = true;
            File dir = null;
            for (int i=0;i<items.getLength();i++) {
                String ref = ((Element)items.item(i)).getAttributeNS(ANDROID, "drawable");
                List<File> files = images.get(ref.replaceFirst("^@drawable/", ""));
                if (!ref.startsWith("@drawable/") || files == null || files.size()!=1) {
                    if (auto) { supported = false; break; }
                    throw new IOException(xml + " requires exactly one PNG for " + ref);
                }
                File png = files.get(0);
                if (dir!=null && !dir.equals(png.getParentFile())) {
                    if (auto) { supported = false; break; }
                    throw new IOException("Mixed densities: "+xml);
                }
                dir = png.getParentFile();
                frames.add(png);
            }
            String key = folder + "_" + name;
            if (items.getLength() == 0) throw new IOException("Empty list: "+xml);
            boolean atlas = true;
            if (auto) {
                if (!supported) report.add(key + " lazy: requires a single PNG density");
                atlas = supported && Auto.select(xml, frames, assets, key, report);
                root.getAttributeNodeNS(AUTO, "precompile").setValue(atlas ? "atlas" : "lazy");
            } else {
                Pack.pack(xml, dir, assets, key, true);
            }
            if (atlas) {
                if (!keep) {
                    for (File png : frames) remove.add(dir.getName()+"/"+png.getName());
                    while (root.hasChildNodes()) root.removeChild(root.getFirstChild());
                }
                root.setAttributeNS(AUTO, root.lookupPrefix(AUTO)+":xframeAtlas", "xframe/"+key+"_compact");
            }
            File replacement = new File(output,"res/"+folder+"/"+xml.getName());
            Files.createDirectories(replacement.getParentFile().toPath());
            TransformerFactory.newInstance().newTransformer().transform(new DOMSource(doc),new StreamResult(replacement));
        }
        for (String decision : report) System.out.println("[XFrame] " + decision);
        Files.write(new File(output, "auto.txt").toPath(), report);
        Files.write(new File(output, "candidates.txt").toPath(), remove);
    }
}
