package io.github.pyaston.snoteplus.extension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Deterministic note-level knowledge graph. Intra-note links do not create
 * edges because a note graph visualizes relationships between different notes;
 * every cross-note link is aggregated by source/target pair with a weight.
 */
final class KnowledgeGraph {
    static final int MAX_NODES = 300;
    static final int MAX_EDGES = 1000;
    static final int MAX_LABEL_LENGTH = 80;

    private final List<Node> nodes;
    private final List<Edge> edges;

    private KnowledgeGraph(List<Node> nodes, List<Edge> edges) {
        this.nodes = Collections.unmodifiableList(new ArrayList<>(nodes));
        this.edges = Collections.unmodifiableList(new ArrayList<>(edges));
    }

    static KnowledgeGraph from(Map<String, String> noteLabels, Iterable<NavigationLink> links) {
        if (noteLabels == null || links == null) throw new IllegalArgumentException("Missing graph input");
        LinkedHashMap<String, String> labels = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : noteLabels.entrySet()) {
            String id = required(entry.getKey(), 256);
            labels.put(id, display(entry.getValue(), id));
        }
        LinkedHashMap<String, LinkAggregate> aggregates = new LinkedHashMap<>();
        for (NavigationLink link : links) {
            if (link == null) throw new IllegalArgumentException("Null link");
            if (!labels.containsKey(link.sourceNoteId)) labels.put(link.sourceNoteId, display("", link.sourceNoteId));
            if (!labels.containsKey(link.targetNoteId)) labels.put(link.targetNoteId, display("", link.targetNoteId));
            if (!link.crossNote()) continue;
            String key = link.sourceNoteId + "\u0000" + link.targetNoteId;
            LinkAggregate aggregate = aggregates.get(key);
            if (aggregate == null) aggregates.put(key, new LinkAggregate(link.sourceNoteId, link.targetNoteId, link.sourceLabel()));
            else aggregate.weight++;
        }
        if (labels.size() > MAX_NODES) throw new IllegalArgumentException("Graph too large");
        ArrayList<Node> nodes = new ArrayList<>();
        for (Map.Entry<String, String> entry : labels.entrySet()) nodes.add(new Node(entry.getKey(), entry.getValue()));
        ArrayList<Edge> edges = new ArrayList<>();
        for (LinkAggregate aggregate : aggregates.values()) {
            if (edges.size() >= MAX_EDGES) throw new IllegalArgumentException("Graph too large");
            Edge edge = new Edge(aggregate.source, aggregate.target, aggregate.label, aggregate.weight);
            // Missing-outline target notes are represented by an id label. Keep only
            // nodes that are actually present in the caller's catalogue or referenced.
            if (labels.containsKey(edge.source) && labels.containsKey(edge.target)) edges.add(edge);
        }
        Collections.sort(edges, new Comparator<Edge>() {
            public int compare(Edge a, Edge b) {
                int bySource = a.source.compareTo(b.source);
                return bySource != 0 ? bySource : a.target.compareTo(b.target);
            }
        });
        return new KnowledgeGraph(nodes, edges);
    }

    int nodeCount() { return nodes.size(); }
    int edgeCount() { return edges.size(); }
    List<Node> nodes() { return nodes; }
    List<Edge> edges() { return edges; }
    Node node(String id) {
        for (Node node : nodes) if (node.id.equals(id)) return node;
        return null;
    }

    int degree(String id) {
        int degree = 0;
        for (Edge edge : edges) {
            if (edge.source.equals(id)) degree++;
            if (edge.target.equals(id)) degree++;
        }
        return degree;
    }

    List<Edge> edgesFor(String id) {
        ArrayList<Edge> result = new ArrayList<>();
        for (Edge edge : edges) if (edge.source.equals(id) || edge.target.equals(id)) result.add(edge);
        return result;
    }

    /** At most {@code limit} highest-degree nodes plus the supplied focus note. */
    KnowledgeGraph focus(String focusNoteId, int limit) {
        if (limit < 1) throw new IllegalArgumentException("Invalid node limit");
        ArrayList<Node> ordered = new ArrayList<>(nodes);
        Collections.sort(ordered, new Comparator<Node>() {
            public int compare(Node a, Node b) {
                int byDegree = Integer.compare(degree(b.id), degree(a.id));
                return byDegree != 0 ? byDegree : a.id.compareTo(b.id);
            }
        });
        LinkedHashSet<String> keep = new LinkedHashSet<>();
        if (focusNoteId != null && node(focusNoteId) != null) keep.add(focusNoteId);
        for (Node node : ordered) {
            if (keep.size() >= limit) break;
            keep.add(node.id);
        }
        ArrayList<Node> selected = new ArrayList<>();
        for (Node node : nodes) if (keep.contains(node.id)) selected.add(node);
        ArrayList<Edge> selectedEdges = new ArrayList<>();
        for (Edge edge : edges) if (keep.contains(edge.source) && keep.contains(edge.target)) selectedEdges.add(edge);
        return new KnowledgeGraph(selected, selectedEdges);
    }

    String toMermaid() {
        StringBuilder out = new StringBuilder("graph LR\n");
        for (Node node : nodes) out.append("  ").append(quote(node.id)).append("[\"").append(escape(node.label)).append("\"]\n");
        for (Edge edge : edges) {
            out.append("  ").append(quote(edge.source)).append(" -->|").append(edge.weight > 1 ? edge.weight : "")
                .append("| ").append(quote(edge.target)).append("\n");
        }
        return out.toString();
    }

    String toDot() {
        StringBuilder out = new StringBuilder("digraph SNotePlus {\n  rankdir=LR;\n");
        for (Node node : nodes) out.append("  \"").append(dot(node.id)).append("\" [label=\"").append(dot(node.label)).append("\"];\n");
        for (Edge edge : edges) out.append("  \"").append(dot(edge.source)).append("\" -> \"").append(dot(edge.target))
            .append("\" [label=\"").append(dot(edge.label)).append("\"];\n");
        out.append("}\n");
        return out.toString();
    }

    private static String required(String value, int max) {
        if (value == null || value.trim().isEmpty() || value.length() > max)
            throw new IllegalArgumentException("Invalid note id");
        return value;
    }

    private static String display(String raw, String id) {
        String value = raw == null ? "" : raw.trim().replace('\n', ' ').replace('\r', ' ');
        if (value.isEmpty()) value = "笔记 " + shortId(id);
        return value.length() <= MAX_LABEL_LENGTH ? value : value.substring(0, MAX_LABEL_LENGTH - 1) + "…";
    }

    private static String shortId(String id) { return id.length() <= 12 ? id : id.substring(0, 8); }

    private static String quote(String value) { return "n_" + value.replaceAll("[^a-zA-Z0-9_]", "_"); }

    private static String escape(String value) { return value.replace("\\", "\\\\").replace("\"", "\\\"") + ""; }

    private static String dot(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }

    static final class Node {
        final String id;
        final String label;
        Node(String id, String label) { this.id = id; this.label = label; }
    }

    static final class Edge {
        final String source;
        final String target;
        final String label;
        final int weight;
        Edge(String source, String target, String label, int weight) {
            this.source = source;
            this.target = target;
            this.label = label;
            this.weight = weight;
        }
    }

    private static final class LinkAggregate {
        final String source;
        final String target;
        final String label;
        int weight = 1;
        LinkAggregate(String source, String target, String label) {
            this.source = source;
            this.target = target;
            this.label = label;
        }
    }
}
