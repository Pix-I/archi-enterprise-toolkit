package com.pixlabs.archi.enterprisetoolkit.model;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.archimatetool.model.IFolder;

/**
 * Finds the folder of another model that matches a folder of this one ("Import into other
 * model", see docs/folder-structures.md).
 * <p>
 * Names are compared by {@link #key}: case, spaces, accents, "-" and "_", and a position number
 * ("1. Context") don't count. For a folder A / B the lookup takes, in the same top folder
 * (Views, Application...) of the other model:
 * <ol>
 * <li>the folder at the same place, A / B;</li>
 * <li>the same folder (same id), renamed or moved since;</li>
 * <li>the only folder that has A and B in its path, in that order, and ends with B: X / A / B or
 * A / X / B. A folder that this model also has, at that very place, is another folder and is left
 * out. With several, none is used: guessing would hide the content in the wrong folder.</li>
 * </ol>
 * When there is none, it looks for A the same way, and B is to be created in it; failing that,
 * both are to be created in the top folder.
 */
final class FolderLookup {

    /** A number that gives a position: "1. ", "2) ", "03 - ", "1.2. "; not "2024 - ", "3-tier" or "2.0 ". */
    private static final String POSITION = "^\\s*\\d{1,2}(\\.\\d{1,2})*\\s*[.)-]\\s+";

    /** How the folder was found. NONE: not even its first level was. */
    enum How {
        SAME_PLACE, SAME_ID, ELSEWHERE, NONE
    }

    /**
     * The folder found (the top folder for NONE), how many levels of the path it stands for (the
     * next ones are to be created in it), how it was found, and the folders that matched equally
     * well, at the deepest level where that happened (empty when it never did).
     */
    record Found(IFolder folder, int levels, How how, List<IFolder> ambiguous) {
    }

    /** A folder below the top folder, with its path from there. */
    private record Place(IFolder folder, List<IFolder> path, List<String> keys) {
    }

    private final Map<IFolder, List<Place>> places = new HashMap<>();

    /** The name as it is compared: "2. Back-End " gives "back end". */
    static String key(String name) {
        String plain = DuplicateNames.normalise(name);
        String text = Normalizer.normalize(plain.replaceFirst(POSITION, ""), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        String key = DuplicateNames.normalise(text.replaceAll("[-_\\u2010-\\u2015]", " "));
        return key.isEmpty() ? plain : key;
    }

    /** The folders from below the top folder down to this one; empty for a top folder. */
    static List<IFolder> path(IFolder folder) {
        List<IFolder> path = new ArrayList<>();
        for(IFolder f = folder; f != null && f.eContainer() instanceof IFolder parent; f = parent) {
            path.add(0, f);
        }
        return path;
    }

    /** The subfolder with this name, the one spelled the same first; or null. */
    static IFolder child(IFolder parent, String name) {
        IFolder found = null;
        for(IFolder child : parent.getFolders()) {
            if(DuplicateNames.normalise(child.getName()).equals(DuplicateNames.normalise(name))) {
                return child;
            }
            if(found == null && key(child.getName()).equals(key(name))) {
                found = child;
            }
        }
        return found;
    }

    /** Finds the folder for path (see {@link #path}, not empty) in the top folder of the other model. */
    Found find(List<IFolder> path, IFolder top) {
        List<String> keys = path.stream().map(f -> key(f.getName())).toList();
        List<Place> there = places(top);
        List<Place> own = places((IFolder)path.get(0).eContainer());
        List<IFolder> ambiguous = List.of();
        for(int levels = path.size(); levels > 0; levels--) {
            List<IFolder> wantedPath = path.subList(0, levels);
            List<String> wanted = keys.subList(0, levels);
            String id = path.get(levels - 1).getId();

            Place samePlace = null;
            for(Place place : there) {
                if(place.keys().equals(wanted) && (samePlace == null || closeness(place, wantedPath) > closeness(samePlace, wantedPath))) {
                    samePlace = place; // same-named neighbours: the closest spelling, then the first in the tree
                }
            }
            if(samePlace != null) {
                return new Found(samePlace.folder(), levels, How.SAME_PLACE, ambiguous);
            }
            for(Place place : there) {
                if(id != null && id.equals(place.folder().getId())) {
                    return new Found(place.folder(), levels, How.SAME_ID, ambiguous);
                }
            }
            List<Place> elsewhere = there.stream()
                    .filter(place -> contains(place.keys(), wanted) && own.stream().noneMatch(o -> o.keys().equals(place.keys())))
                    .toList();
            if(elsewhere.size() == 1) {
                return new Found(elsewhere.get(0).folder(), levels, How.ELSEWHERE, ambiguous);
            }
            if(elsewhere.size() > 1 && ambiguous.isEmpty()) {
                ambiguous = elsewhere.stream().map(Place::folder).toList();
            }
        }
        return new Found(top, 0, How.NONE, ambiguous);
    }

    /** How many folders of the path are the same one (same id) or are spelled the same. */
    private static int closeness(Place place, List<IFolder> wanted) {
        int score = 0;
        for(int i = 0; i < wanted.size(); i++) {
            IFolder folder = place.path().get(i);
            if(folder.getId() != null && folder.getId().equals(wanted.get(i).getId())) {
                score++;
            }
            if(DuplicateNames.normalise(folder.getName()).equals(DuplicateNames.normalise(wanted.get(i).getName()))) {
                score++;
            }
        }
        return score;
    }

    /** Whether path ends with the last wanted name and has the others before it, in order. */
    private static boolean contains(List<String> path, List<String> wanted) {
        int left = wanted.size() - 1;
        if(!path.get(path.size() - 1).equals(wanted.get(left))) {
            return false;
        }
        for(int i = path.size() - 2; i >= 0 && left > 0; i--) {
            if(path.get(i).equals(wanted.get(left - 1))) {
                left--;
            }
        }
        return left == 0;
    }

    /** Every folder below top, in tree order (read once: the import changes nothing until it runs). */
    private List<Place> places(IFolder top) {
        List<Place> known = places.get(top);
        if(known == null) {
            known = new ArrayList<>();
            collect(top, List.of(), known);
            places.put(top, known);
        }
        return known;
    }

    private static void collect(IFolder parent, List<IFolder> parentPath, List<Place> into) {
        for(IFolder folder : parent.getFolders()) {
            List<IFolder> path = new ArrayList<>(parentPath);
            path.add(folder);
            into.add(new Place(folder, path, path.stream().map(f -> key(f.getName())).toList()));
            collect(folder, path, into);
        }
    }
}
