package io.github.pyaston.snoteplus.extension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Cross-note read model for outgoing links, backlinks and broken anchors.
 * It is rebuilt from the extension's own stores and never reads note content.
 */
final class LinkDirectory {
    static final int MAX_LINKS = 20000;
    private final List<NavigationLink> links;

    LinkDirectory(Iterable<NavigationLink> input) {
        ArrayList<NavigationLink> copy = new ArrayList<>();
        Set<String> ids = new LinkedHashSet<>();
        for (NavigationLink link : input) {
            if (link == null) throw new IllegalArgumentException("Null link");
            if (!ids.add(link.id)) throw new IllegalArgumentException("Duplicate link id");
            copy.add(link);
            if (copy.size() > MAX_LINKS) throw new IllegalArgumentException("Too many links");
        }
        links = Collections.unmodifiableList(copy);
    }

    static LinkDirectory empty() { return new LinkDirectory(Collections.<NavigationLink>emptyList()); }
    int size() { return links.size(); }
    List<NavigationLink> all() { return links; }

    List<NavigationLink> outgoing(String noteId) {
        ArrayList<NavigationLink> result = new ArrayList<>();
        for (NavigationLink link : links) if (link.sourceNoteId.equals(noteId)) result.add(link);
        return result;
    }

    List<NavigationLink> incoming(String noteId) {
        ArrayList<NavigationLink> result = new ArrayList<>();
        for (NavigationLink link : links) if (link.targetNoteId.equals(noteId)) result.add(link);
        return result;
    }

    List<NavigationLink> incoming(String noteId, String pageId) {
        ArrayList<NavigationLink> result = new ArrayList<>();
        for (NavigationLink link : links)
            if (link.targetNoteId.equals(noteId) && link.targetPageId.equals(pageId)) result.add(link);
        return result;
    }

    Set<String> noteIds() {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (NavigationLink link : links) {
            result.add(link.sourceNoteId);
            result.add(link.targetNoteId);
        }
        return Collections.unmodifiableSet(result);
    }

    /** Links whose source or target page is no longer in the supplied page-id map. */
    List<BrokenLink> broken(Map<String, ? extends Set<String>> pagesByNote) {
        ArrayList<BrokenLink> result = new ArrayList<>();
        for (NavigationLink link : links) {
            Set<String> source = pagesByNote.get(link.sourceNoteId);
            Set<String> target = pagesByNote.get(link.targetNoteId);
            boolean sourceMissing = source == null || !source.contains(link.sourcePageId);
            boolean targetMissing = target == null || !target.contains(link.targetPageId);
            if (sourceMissing || targetMissing) result.add(new BrokenLink(link, sourceMissing, targetMissing));
        }
        return result;
    }

    NavigationLinkIndex indexFor(String sourceNoteId) {
        ArrayList<NavigationLink> result = new ArrayList<>();
        for (NavigationLink link : links) if (link.sourceNoteId.equals(sourceNoteId)) result.add(link);
        return new NavigationLinkIndex(result);
    }

    static final class BrokenLink {
        final NavigationLink link;
        final boolean sourceMissing;
        final boolean targetMissing;
        BrokenLink(NavigationLink link, boolean sourceMissing, boolean targetMissing) {
            this.link = link;
            this.sourceMissing = sourceMissing;
            this.targetMissing = targetMissing;
        }
    }

    /** Convenience grouping used by dialogs that display backlinks per note. */
    Map<String, List<NavigationLink>> incomingBySource(String targetNoteId) {
        LinkedHashMap<String, List<NavigationLink>> result = new LinkedHashMap<>();
        for (NavigationLink link : links) {
            if (!link.targetNoteId.equals(targetNoteId)) continue;
            List<NavigationLink> bucket = result.get(link.sourceNoteId);
            if (bucket == null) {
                bucket = new ArrayList<>();
                result.put(link.sourceNoteId, bucket);
            }
            bucket.add(link);
        }
        return result;
    }
}
