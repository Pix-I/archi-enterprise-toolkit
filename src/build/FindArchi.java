import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Build helper: finds the newest Archi install under a folder and prints its
 * plugins folder, e.g. for "C:/Program Files/Archimate Tool" holding two versions.
 * <p>
 * Run by pom.xml as a single-file Java program: java FindArchi.java <folder>
 * <p>
 * Looks (a few levels deep) for "plugins" folders holding Archi's model bundle,
 * com.archimatetool.model_<version>, and picks the highest version
 * (5.12.0.202611181347 is newer than 5.9.1.202501011200). The folder itself may be
 * a plugins folder or an Archi install.
 */
public class FindArchi {

    private static final int MAX_DEPTH = 4;
    private static final Pattern MODEL = Pattern.compile("com\\.archimatetool\\.model_(\\d+(?:\\.\\d+)*)(?:\\.[^.]*)?(?:\\.jar)?");

    record Found(Path plugins, String version) {
    }

    public static void main(String[] args) throws IOException {
        if(args.length != 1) {
            System.err.println("Usage: java FindArchi.java <folder to search>");
            System.exit(2);
        }
        Path root = Path.of(args[0]);
        if(!Files.isDirectory(root)) {
            System.err.println("Archi not found: " + root + " is not a folder.");
            System.exit(1);
        }
        List<Found> found = new ArrayList<>();
        search(root, 0, found);
        if(found.isEmpty()) {
            System.err.println("Archi not found: no plugins folder with com.archimatetool.model_* under " + root + ".");
            System.exit(1);
        }
        Found newest = found.get(0);
        for(Found candidate : found) {
            if(compare(candidate.version(), newest.version()) > 0) {
                newest = candidate;
            }
        }
        if(found.size() > 1) {
            for(Found candidate : found) {
                System.err.println("Found Archi model " + candidate.version() + " in " + candidate.plugins());
            }
        }
        System.out.print(newest.plugins().toAbsolutePath());
    }

    private static void search(Path dir, int depth, List<Found> found) throws IOException {
        String version = modelVersion(dir);
        if(version != null) {
            found.add(new Found(dir, version));
            return; // a plugins folder: don't look inside its bundles
        }
        if(depth >= MAX_DEPTH) {
            return;
        }
        try(DirectoryStream<Path> children = Files.newDirectoryStream(dir, Files::isDirectory)) {
            for(Path child : children) {
                search(child, depth + 1, found);
            }
        }
        catch(IOException ex) {
            // unreadable folder (permissions): skip it
        }
    }

    /** The version of com.archimatetool.model in this folder, or null if it is not an Archi plugins folder. */
    private static String modelVersion(Path dir) {
        String best = null;
        try(DirectoryStream<Path> entries = Files.newDirectoryStream(dir, "com.archimatetool.model_*")) {
            for(Path entry : entries) {
                Matcher matcher = MODEL.matcher(entry.getFileName().toString());
                if(matcher.matches() && (best == null || compare(matcher.group(1), best) > 0)) {
                    best = matcher.group(1);
                }
            }
        }
        catch(IOException ex) {
            return null;
        }
        return best;
    }

    /** Compares dotted versions number by number: 5.12.0 > 5.9.1. */
    static int compare(String a, String b) {
        String[] x = a.split("\\.");
        String[] y = b.split("\\.");
        for(int i = 0; i < Math.max(x.length, y.length); i++) {
            long p = i < x.length ? Long.parseLong(x[i]) : 0;
            long q = i < y.length ? Long.parseLong(y[i]) : 0;
            if(p != q) {
                return Long.compare(p, q);
            }
        }
        return 0;
    }
}
