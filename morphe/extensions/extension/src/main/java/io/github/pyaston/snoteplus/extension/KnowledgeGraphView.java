package io.github.pyaston.snoteplus.extension;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

/** Dependency-free circular graph view. Tapping a node reports its note id. */
final class KnowledgeGraphView extends View {
    interface OnNodeClickListener { void onNodeClick(String noteId); }

    private final KnowledgeGraph graph;
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint node = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint focus = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint label = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final String focusNoteId;
    private final float density;
    private final float[] xs;
    private final float[] ys;
    private final float nodeRadius;
    private OnNodeClickListener listener;

    KnowledgeGraphView(Context context, KnowledgeGraph graph, String focusNoteId,
            int textColor, int lineColor, int nodeColor, int focusColor) {
        super(context);
        if (graph == null) throw new IllegalArgumentException("Missing graph");
        this.graph = graph;
        this.focusNoteId = focusNoteId;
        density = context.getResources().getDisplayMetrics().density;
        xs = new float[graph.nodeCount()];
        ys = new float[graph.nodeCount()];
        nodeRadius = 17 * density;
        edge.setColor(lineColor);
        edge.setStrokeWidth(1.5f * density);
        edge.setStyle(Paint.Style.STROKE);
        node.setColor(nodeColor);
        focus.setColor(focusColor);
        label.setColor(textColor);
        label.setTextSize(11 * density);
        setContentDescription("笔记知识图谱，点击节点打开笔记");
    }

    void setOnNodeClickListener(OnNodeClickListener listener) { this.listener = listener; }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, heightSpec);
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), widthSpec),
            resolveSize(Math.round(360 * density), heightSpec));
        layoutNodes(getMeasuredWidth(), getMeasuredHeight());
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutNodes(w, h);
    }

    private void layoutNodes(int width, int height) {
        int count = graph.nodeCount();
        float cx = width / 2f, cy = height / 2f;
        if (count == 1) {
            xs[0] = cx;
            ys[0] = cy;
            return;
        }
        float radiusX = Math.max(20f, width * .32f);
        float radiusY = Math.max(20f, height * .30f);
        for (int i = 0; i < count; i++) {
            double angle = -Math.PI / 2d + i * 2d * Math.PI / count;
            xs[i] = cx + (float) Math.cos(angle) * radiusX;
            ys[i] = cy + (float) Math.sin(angle) * radiusY;
        }
    }

    private int index(String noteId) {
        for (int i = 0; i < graph.nodeCount(); i++) if (graph.nodes().get(i).id.equals(noteId)) return i;
        return -1;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        for (KnowledgeGraph.Edge item : graph.edges()) {
            int from = index(item.source), to = index(item.target);
            if (from < 0 || to < 0) continue;
            float dx = xs[to] - xs[from], dy = ys[to] - ys[from];
            double length = Math.sqrt(dx * dx + dy * dy);
            if (length < 1e-3) continue;
            float ux = (float) (dx / length), uy = (float) (dy / length);
            float sx = xs[from] + ux * (nodeRadius + 3 * density);
            float sy = ys[from] + uy * (nodeRadius + 3 * density);
            float ex = xs[to] - ux * (nodeRadius + 5 * density);
            float ey = ys[to] - uy * (nodeRadius + 5 * density);
            canvas.drawLine(sx, sy, ex, ey, edge);
            float ax = ex - ux * 8 * density, ay = ey - uy * 8 * density;
            canvas.drawLine(ex, ey, ax - uy * 4 * density, ay + ux * 4 * density, edge);
            canvas.drawLine(ex, ey, ax + uy * 4 * density, ay - ux * 4 * density, edge);
        }
        float textWidth = 92 * density;
        for (int i = 0; i < graph.nodeCount(); i++) {
            KnowledgeGraph.Node item = graph.nodes().get(i);
            boolean isFocus = item.id.equals(focusNoteId);
            canvas.drawCircle(xs[i], ys[i], nodeRadius + (isFocus ? 3 * density : 0), isFocus ? focus : node);
            String title = TextUtils.ellipsize(item.label, label, textWidth, TextUtils.TruncateAt.END).toString();
            float width = label.measureText(title);
            float baseline = ys[i] + nodeRadius + 18 * density;
            if (baseline > getHeight() - 4 * density) baseline = ys[i] - nodeRadius - 8 * density;
            canvas.drawText(title, Math.max(4 * density,
                Math.min(getWidth() - width - 4 * density, xs[i] - width / 2f)), baseline, label);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() != MotionEvent.ACTION_UP) return true;
        float best = Float.MAX_VALUE;
        int hit = -1;
        for (int i = 0; i < graph.nodeCount(); i++) {
            float dx = event.getX() - xs[i], dy = event.getY() - ys[i];
            float distance = dx * dx + dy * dy;
            if (distance < best) {
                best = distance;
                hit = i;
            }
        }
        float limit = (nodeRadius + 18 * density) * (nodeRadius + 18 * density);
        if (hit >= 0 && best <= limit && listener != null) {
            performClick();
            listener.onNodeClick(graph.nodes().get(hit).id);
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }
}
