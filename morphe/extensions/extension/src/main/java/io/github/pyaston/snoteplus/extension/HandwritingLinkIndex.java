package io.github.pyaston.snoteplus.extension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable per-note index for handwriting-area links. */
final class HandwritingLinkIndex {
    static final int MAX_LINKS = 1000;
    private final List<HandwritingLink> links;

    HandwritingLinkIndex(List<HandwritingLink> input) {
        if (input == null || input.size() > MAX_LINKS)
            throw new IllegalArgumentException("Invalid link collection");
        ArrayList<HandwritingLink> copy = new ArrayList<>();
        for (int i = 0; i < input.size(); i++) {
            HandwritingLink link = input.get(i);
            if (link == null) throw new IllegalArgumentException("Null link");
            for (int j = 0; j < copy.size(); j++) {
                if (copy.get(j).id.equals(link.id))
                    throw new IllegalArgumentException("Duplicate link id");
            }
            copy.add(link);
        }
        links = Collections.unmodifiableList(copy);
    }

    static HandwritingLinkIndex empty() {
        return new HandwritingLinkIndex(Collections.<HandwritingLink>emptyList());
    }

    int size() { return links.size(); }
    HandwritingLink get(int index) { return links.get(index); }
    List<HandwritingLink> all() { return links; }

    /**
     * Finds the most specific matching region. If regions overlap, the smallest
     * rectangle wins; ties preserve creation order.
     */
    HandwritingLink findAt(String pageId, float x, float y) {
        if (pageId == null || Float.isNaN(x) || Float.isNaN(y)
                || Float.isInfinite(x) || Float.isInfinite(y)) return null;
        HandwritingLink match = null;
        for (int i = 0; i < links.size(); i++) {
            HandwritingLink candidate = links.get(i);
            if (candidate.sourcePageId.equals(pageId) && candidate.contains(x, y)
                    && (match == null || candidate.area() < match.area())) {
                match = candidate;
            }
        }
        return match;
    }

    HandwritingLinkIndex upsert(HandwritingLink next) {
        if (next == null) throw new IllegalArgumentException("Missing link");
        ArrayList<HandwritingLink> copy = new ArrayList<>(links);
        for (int i = 0; i < copy.size(); i++) {
            if (copy.get(i).id.equals(next.id)) {
                copy.set(i, next);
                return new HandwritingLinkIndex(copy);
            }
        }
        if (copy.size() >= MAX_LINKS) throw new IllegalArgumentException("Link limit reached");
        copy.add(next);
        return new HandwritingLinkIndex(copy);
    }

    HandwritingLinkIndex remove(String id) {
        ArrayList<HandwritingLink> copy = new ArrayList<>();
        boolean found = false;
        for (int i = 0; i < links.size(); i++) {
            HandwritingLink link = links.get(i);
            if (link.id.equals(id)) found = true;
            else copy.add(link);
        }
        return found ? new HandwritingLinkIndex(copy) : this;
    }

    /**
     * Remove links whose clickable source was on a deleted page.
     * Links targeting a deleted page are retained so they can be reported as broken,
     * rather than silently redirected to a different page.
     */
    HandwritingLinkIndex withoutSourcePage(String pageId) {
        ArrayList<HandwritingLink> copy = new ArrayList<>();
        for (int i = 0; i < links.size(); i++) {
            HandwritingLink link = links.get(i);
            if (!link.sourcePageId.equals(pageId)) copy.add(link);
        }
        return copy.size() == links.size() ? this : new HandwritingLinkIndex(copy);
    }
}
