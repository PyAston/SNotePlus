package io.github.pyaston.snoteplus.extension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Immutable per-note link index. It resolves overlapping source regions by
 * choosing the smallest one, then the earliest created entry.
 */
final class NavigationLinkIndex {
    static final int MAX_LINKS = 2000;
    private final List<NavigationLink> links;

    NavigationLinkIndex(List<NavigationLink> input) {
        if (input == null || input.size() > MAX_LINKS)
            throw new IllegalArgumentException("Invalid link collection");
        ArrayList<NavigationLink> copy = new ArrayList<>();
        for (int i = 0; i < input.size(); i++) {
            NavigationLink link = input.get(i);
            if (link == null) throw new IllegalArgumentException("Null link");
            for (int j = 0; j < copy.size(); j++)
                if (copy.get(j).id.equals(link.id))
                    throw new IllegalArgumentException("Duplicate link id");
            copy.add(link);
        }
        links = Collections.unmodifiableList(copy);
    }

    static NavigationLinkIndex empty() {
        return new NavigationLinkIndex(Collections.<NavigationLink>emptyList());
    }

    int size() { return links.size(); }
    NavigationLink get(int index) { return links.get(index); }
    List<NavigationLink> all() { return links; }

    NavigationLink findAt(String pageId, float x, float y) {
        if (pageId == null || Float.isNaN(x) || Float.isNaN(y)
                || Float.isInfinite(x) || Float.isInfinite(y)) return null;
        NavigationLink match = null;
        for (int i = 0; i < links.size(); i++) {
            NavigationLink candidate = links.get(i);
            if (candidate.contains(pageId, x, y)
                    && (match == null || candidate.sourceArea() < match.sourceArea()
                        || (candidate.sourceArea() == match.sourceArea() && candidate.createdAt < match.createdAt))) {
                match = candidate;
            }
        }
        return match;
    }

    NavigationLinkIndex upsert(NavigationLink next) {
        if (next == null) throw new IllegalArgumentException("Missing link");
        ArrayList<NavigationLink> copy = new ArrayList<>(links);
        for (int i = 0; i < copy.size(); i++) {
            if (copy.get(i).id.equals(next.id)) {
                copy.set(i, next);
                return new NavigationLinkIndex(copy);
            }
        }
        if (copy.size() >= MAX_LINKS) throw new IllegalArgumentException("Link limit reached");
        copy.add(next);
        return new NavigationLinkIndex(copy);
    }

    NavigationLinkIndex remove(String id) {
        ArrayList<NavigationLink> copy = new ArrayList<>();
        boolean found = false;
        for (int i = 0; i < links.size(); i++) {
            NavigationLink link = links.get(i);
            if (link.id.equals(id)) found = true;
            else copy.add(link);
        }
        return found ? new NavigationLinkIndex(copy) : this;
    }

    NavigationLinkIndex withoutSourcePage(String pageId) {
        ArrayList<NavigationLink> copy = new ArrayList<>();
        for (int i = 0; i < links.size(); i++) {
            NavigationLink link = links.get(i);
            if (!link.sourcePageId.equals(pageId)) copy.add(link);
        }
        return copy.size() == links.size() ? this : new NavigationLinkIndex(copy);
    }
}
