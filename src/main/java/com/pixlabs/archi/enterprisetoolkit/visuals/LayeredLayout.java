package com.pixlabs.archi.enterprisetoolkit.visuals;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/**
 * The layout Prettify diagram gives the figures of one container (the view, or a figure
 * holding others): a layered layout (Sugiyama), kept simple.
 * <ol>
 * <li>The figures linked by connections form groups; each group is laid out on its own, then
 * the groups are packed in rows, the biggest first and the unlinked figures last, into a block
 * about as wide as a screen is for its height (so the whole view fits on the screen).</li>
 * <li>In a group, each connection points down (an edge's {@code from} above its {@code to}); a
 * cycle is broken by turning one of its connections round. Each figure goes in a row (a layer)
 * below the figures pointing to it, as high as it can, and a figure no connection points to
 * sits just above the highest figure it points to (so a connection is as short as it can be).</li>
 * <li>A connection crossing several rows gets a point in each row it crosses, so the figures
 * keep out of its way. The order of the figures in each row is then the average position of
 * what they are linked to in the row above, then below, again and again (24 sweeps), keeping
 * the order with the fewest crossing connections.</li>
 * <li>Each figure is then pulled across under the middle of what it is linked to, without
 * overlapping its neighbours or changing their order, so linked figures are close by.</li>
 * <li>The group is laid out both top to bottom and left to right, and the one closest to
 * the screen's shape is kept (top to bottom unless it is much too wide).</li>
 * </ol>
 * It works on sizes and links only (no Archi model), so it can be tried out on its own.
 */
public final class LayeredLayout {

    /**
     * A figure: its size, where its middle is now (NaN when it has no place yet: the rows start
     * in that order, so a view laid out already stays as it is), and its band (its ArchiMate
     * layer from the top, -1 for none): every figure of a band is in rows above those of the
     * bands below it, e.g. all the applications above all the technology.
     */
    public record Node(int width, int height, double x, double y, int band) {

        public Node(int width, int height) {
            this(width, height, Double.NaN, Double.NaN, -1);
        }

        public Node(int width, int height, double x, double y) {
            this(width, height, x, y, -1);
        }
    }

    /**
     * A connection, pointing down: from is drawn above to (when it can be). A same-row
     * connection (a flow or triggering in one ArchiMate layer) keeps its two figures side by
     * side in one row, from on the left. A weak one (between figures nested in two figures of
     * one layer, e.g. software in two servers) only keeps its figures close: it sets no rows,
     * so such figures wrap into a grid rather than a long chain.
     */
    public record Edge(int from, int to, boolean sameRow, boolean weak) {

        public Edge(int from, int to) {
            this(from, to, false, false);
        }

        public Edge(int from, int to, boolean sameRow) {
            this(from, to, sameRow, false);
        }
    }

    /**
     * Where each node goes (its top-left corner, from 0,0), the size of the whole, and for each
     * edge (in the order given) the points it bends at, from its from to its to: one in each
     * row it crosses, in the lane kept for it (none for an edge between neighbouring rows).
     */
    public record Placement(int[] x, int[] y, int width, int height, int[][][] bends) {
    }

    /** A screen's width for its height: the shape the layout aims at. */
    static final double ASPECT = 1.2;
    /** Space between figures in a row. */
    static final int GAP = 30;
    /** Space between rows (room for the connections between them). */
    static final int ROW_GAP = 60;
    /** Space between groups of linked figures. */
    static final int GROUP_GAP = 50;
    /** The width (or height) kept for a connection crossing a row. */
    static final int DUMMY = 10;
    private static final int SWEEPS = 24;

    private LayeredLayout() {
    }

    public static Placement layout(List<Node> nodes, List<Edge> edges) {
        // laid out again from where the last round put the figures, until it stays: what running
        // it again on the result would give, so a laid-out view stays as it is
        Placement last = once(nodes, edges);
        for(int round = 0; round < 6; round++) {
            List<Node> settled = new ArrayList<>();
            for(int i = 0; i < nodes.size(); i++) {
                Node node = nodes.get(i);
                settled.add(new Node(node.width(), node.height(), last.x()[i] + node.width() / 2.0, last.y()[i] + node.height() / 2.0, node.band()));
            }
            Placement next = once(settled, edges);
            if(Arrays.equals(next.x(), last.x()) && Arrays.equals(next.y(), last.y())) {
                return next;
            }
            last = next;
        }
        return last;
    }

    private static Placement once(List<Node> nodes, List<Edge> edges) {
        int n = nodes.size();
        int[] x = new int[n];
        int[] y = new int[n];
        int[][][] bends = new int[edges.size()][][];
        Arrays.fill(bends, new int[0][]);
        if(n == 0) {
            return new Placement(x, y, 0, 0, bends);
        }
        // the groups of linked figures
        int[] group = new int[n];
        Arrays.fill(group, -1);
        List<List<Integer>> neighbours = new ArrayList<>();
        for(int i = 0; i < n; i++) {
            neighbours.add(new ArrayList<>());
        }
        for(Edge e : edges) {
            if(e.from() != e.to() && e.from() >= 0 && e.to() >= 0 && e.from() < n && e.to() < n) {
                neighbours.get(e.from()).add(e.to());
                neighbours.get(e.to()).add(e.from());
            }
        }
        List<List<Integer>> groups = new ArrayList<>();
        for(int i = 0; i < n; i++) {
            if(group[i] >= 0) {
                continue;
            }
            List<Integer> members = new ArrayList<>();
            Deque<Integer> todo = new ArrayDeque<>(List.of(i));
            group[i] = groups.size();
            while(!todo.isEmpty()) {
                int at = todo.pop();
                members.add(at);
                for(int next : neighbours.get(at)) {
                    if(group[next] < 0) {
                        group[next] = groups.size();
                        todo.push(next);
                    }
                }
            }
            members.sort(Integer::compare);
            groups.add(members);
        }

        // each group laid out on its own
        List<Block> blocks = new ArrayList<>();
        for(List<Integer> members : groups) {
            List<Edge> inside = new ArrayList<>();
            List<Integer> given = new ArrayList<>(); // the index of each inside edge in edges
            for(int k = 0; k < edges.size(); k++) {
                Edge e = edges.get(k);
                if(e.from() != e.to() && e.from() >= 0 && e.to() >= 0 && e.from() < n && e.to() < n && group[e.from()] == group[members.get(0)]) {
                    inside.add(new Edge(members.indexOf(e.from()), members.indexOf(e.to()), e.sameRow(), e.weak()));
                    given.add(k);
                }
            }
            List<Node> own = members.stream().map(nodes::get).toList();
            blocks.add(new Block(members, given, members.size() == 1
                    ? new Placement(new int[1], new int[1], own.get(0).width(), own.get(0).height(), new int[0][][])
                    : group(own, inside)));
        }

        // packed in rows: linked groups first (the biggest first), then the figures on their own
        // (in their order), the rows about as wide as the screen's shape asks for the whole area
        List<Block> sorted = new ArrayList<>(blocks);
        sorted.sort(Comparator.<Block>comparingInt(b -> b.members().size() > 1 ? 0 : 1)
                .thenComparing(Comparator.<Block>comparingLong(b -> (long)b.placement().width() * b.placement().height()).reversed()
                        .thenComparingInt(b -> b.members().get(0))));
        for(int i = 0; i < sorted.size(); i++) {
            if(sorted.get(i).members().size() == 1) {
                sorted.subList(i, sorted.size()).sort(Comparator.comparingInt(b -> b.members().get(0)));
                break;
            }
        }
        long area = 0;
        int widest = 0;
        for(Block b : sorted) {
            area += (long)(b.placement().width() + GROUP_GAP) * (b.placement().height() + GROUP_GAP);
            widest = Math.max(widest, b.placement().width());
        }
        int limit = Math.max(widest, (int)Math.sqrt(area * ASPECT));
        int cx = 0;
        int cy = 0;
        int rowHeight = 0;
        int width = 0;
        int height = 0;
        for(Block b : sorted) {
            Placement p = b.placement();
            if(cx > 0 && cx + p.width() > limit) {
                cx = 0;
                cy += rowHeight + GROUP_GAP;
                rowHeight = 0;
            }
            for(int i = 0; i < b.members().size(); i++) {
                x[b.members().get(i)] = cx + p.x()[i];
                y[b.members().get(i)] = cy + p.y()[i];
            }
            for(int k = 0; k < b.edges().size(); k++) {
                int[][] points = new int[p.bends()[k].length][];
                for(int j = 0; j < points.length; j++) {
                    points[j] = new int[] {cx + p.bends()[k][j][0], cy + p.bends()[k][j][1]};
                }
                bends[b.edges().get(k)] = points;
            }
            width = Math.max(width, cx + p.width());
            height = Math.max(height, cy + p.height());
            rowHeight = Math.max(rowHeight, p.height());
            cx += p.width() + GROUP_GAP;
        }
        return new Placement(x, y, width, height, bends);
    }

    private record Block(List<Integer> members, List<Integer> edges, Placement placement) {
    }

    /** One group of linked figures: top to bottom, or left to right when that fits the screen much better. */
    static Placement group(List<Node> nodes, List<Edge> edges) {
        Placement down = layered(nodes, edges, false);
        Placement across = layered(nodes, edges, true);
        // ArchiMate reads top to bottom (business above application above technology): kept unless much worse
        double downScore = Math.abs(Math.log((double)Math.max(1, down.width()) / Math.max(1, down.height()) / ASPECT));
        double acrossScore = Math.abs(Math.log((double)Math.max(1, across.width()) / Math.max(1, across.height()) / ASPECT));
        return acrossScore + 0.3 < downScore ? across : down;
    }

    /**
     * The layered layout of one group; across: the rows become columns, left to right. The
     * figures linked by same-row connections are first made one block (side by side in the
     * flow's order), laid out as one figure, then put back side by side in it.
     */
    static Placement layered(List<Node> nodes, List<Edge> edges, boolean across) {
        int n = nodes.size();
        // the longest a row may be: what keeps the whole about the screen's shape
        double area = 0;
        int longest = 0;
        for(Node node : nodes) {
            area += (double)(node.width() + GAP) * (node.height() + ROW_GAP);
            longest = Math.max(longest, across ? node.height() : node.width());
        }
        // with some room: rows are rarely full
        double rowLimit = Math.max(longest, 1.15 * (across ? Math.sqrt(area / ASPECT) : Math.sqrt(area * ASPECT)));
        int[] root = new int[n];
        for(int i = 0; i < n; i++) {
            root[i] = i;
        }
        for(Edge e : edges) {
            if(e.sameRow() && !e.weak()) {
                root[find(root, e.from())] = find(root, e.to());
            }
        }
        // the blocks, each in the flow's order (its same-row connections from left to right; ties: as given)
        List<List<Integer>> blocks = new ArrayList<>();
        int[] blockOf = new int[n];
        java.util.Map<Integer, Integer> byRoot = new java.util.LinkedHashMap<>();
        for(int i = 0; i < n; i++) {
            Integer b = byRoot.get(find(root, i));
            if(b == null) {
                b = blocks.size();
                byRoot.put(find(root, i), b);
                blocks.add(new ArrayList<>());
            }
            blocks.get(b).add(i);
            blockOf[i] = b;
        }
        for(List<Integer> block : blocks) {
            if(block.size() < 2) {
                continue;
            }
            List<int[]> flows = new ArrayList<>();
            for(Edge e : edges) {
                if(e.sameRow() && block.contains(e.from()) && block.contains(e.to())) {
                    flows.add(new int[] {e.from(), e.to()});
                }
            }
            // in the flow's order (a cycle is broken where it closes)
            List<Integer> ordered = new ArrayList<>();
            List<Integer> left = new ArrayList<>(block);
            while(!left.isEmpty()) {
                Integer next = null;
                for(int v : left) {
                    boolean waits = false;
                    for(int[] f : flows) {
                        if(f[1] == v && left.contains(f[0])) {
                            waits = true;
                            break;
                        }
                    }
                    if(!waits) {
                        next = v;
                        break;
                    }
                }
                if(next == null) {
                    next = left.get(0);
                }
                ordered.add(next);
                left.remove(next);
            }
            block.clear();
            block.addAll(best(ordered, flows));
        }
        // the blocks as figures: side by side along the row
        List<Node> blockNodes = new ArrayList<>();
        for(List<Integer> block : blocks) {
            int along = 0;
            int thick = 0;
            for(int v : block) {
                Node node = nodes.get(v);
                along += (across ? node.height() : node.width()) + (along > 0 ? GAP : 0);
                thick = Math.max(thick, across ? node.width() : node.height());
            }
            double hx = block.stream().mapToDouble(v -> nodes.get(v).x()).average().orElse(Double.NaN);
            double hy = block.stream().mapToDouble(v -> nodes.get(v).y()).average().orElse(Double.NaN);
            int band = block.stream().mapToInt(v -> nodes.get(v).band()).filter(b -> b >= 0).min().orElse(-1);
            blockNodes.add(across ? new Node(thick, along, hx, hy, band) : new Node(along, thick, hx, hy, band));
        }
        // where each figure sits along its block, from the block's middle: a connection's port
        double[] port = new double[n];
        for(int b = 0; b < blocks.size(); b++) {
            double along = 0;
            double length = across ? blockNodes.get(b).height() : blockNodes.get(b).width();
            for(int v : blocks.get(b)) {
                double size = across ? nodes.get(v).height() : nodes.get(v).width();
                port[v] = along + size / 2 - length / 2;
                along += size + GAP;
            }
        }
        List<Edge> blockEdges = new ArrayList<>();
        List<double[]> ports = new ArrayList<>();
        int[] edgeOf = new int[edges.size()];
        for(int k = 0; k < edges.size(); k++) {
            Edge e = edges.get(k);
            edgeOf[k] = -1;
            if(!e.sameRow() && blockOf[e.from()] != blockOf[e.to()]) {
                edgeOf[k] = blockEdges.size();
                blockEdges.add(new Edge(blockOf[e.from()], blockOf[e.to()], false, e.weak()));
                ports.add(new double[] {port[e.from()], port[e.to()]});
            }
        }
        // a block longer than a row may be: its figures are laid out as the others (its flow goes down)
        List<Edge> loosened = null;
        for(int b = 0; b < blocks.size(); b++) {
            Node block = blockNodes.get(b);
            if(blocks.get(b).size() > 1 && (across ? block.height() : block.width()) > rowLimit) {
                if(loosened == null) {
                    loosened = new ArrayList<>(edges);
                }
                for(int k = 0; k < loosened.size(); k++) {
                    Edge e = loosened.get(k);
                    if(e.sameRow() && blockOf[e.from()] == b) {
                        loosened.set(k, new Edge(e.from(), e.to(), false, e.weak()));
                    }
                }
            }
        }
        if(loosened != null) {
            return layered(nodes, loosened, across);
        }
        Placement p = core(blockNodes, blockEdges, ports, across, rowLimit);
        int[] x = new int[n];
        int[] y = new int[n];
        for(int b = 0; b < blocks.size(); b++) {
            int along = 0;
            Node block = blockNodes.get(b);
            for(int v : blocks.get(b)) {
                Node node = nodes.get(v);
                if(across) {
                    x[v] = p.x()[b] + (block.width() - node.width()) / 2;
                    y[v] = p.y()[b] + along;
                    along += node.height() + GAP;
                }
                else {
                    x[v] = p.x()[b] + along;
                    y[v] = p.y()[b] + (block.height() - node.height()) / 2;
                    along += node.width() + GAP;
                }
            }
        }
        int[][][] bends = new int[edges.size()][][];
        for(int k = 0; k < edges.size(); k++) {
            Edge e = edges.get(k);
            bends[k] = edgeOf[k] < 0 ? new int[0][] : p.bends()[edgeOf[k]];
            int b = blockOf[e.from()];
            if(e.sameRow() && b == blockOf[e.to()] && Math.abs(blocks.get(b).indexOf(e.from()) - blocks.get(b).indexOf(e.to())) > 1) {
                // figures in between: over them, just above the row (left of the column across)
                int[] from = {x[e.from()] + nodes.get(e.from()).width() / 2, y[e.from()] + nodes.get(e.from()).height() / 2};
                int[] to = {x[e.to()] + nodes.get(e.to()).width() / 2, y[e.to()] + nodes.get(e.to()).height() / 2};
                bends[k] = across
                        ? new int[][] {{p.x()[b] - BRIDGE, from[1]}, {p.x()[b] - BRIDGE, to[1]}}
                        : new int[][] {{from[0], p.y()[b] - BRIDGE}, {to[0], p.y()[b] - BRIDGE}};
            }
        }
        return new Placement(x, y, p.width(), p.height(), bends);
    }

    /** How far above a row a same-row connection goes over the figures between its ends. */
    static final int BRIDGE = 20;

    /**
     * The order of a same-row block with the shortest same-row connections (fewest figures to
     * go over), then the most of them left to right; the flow's order when the block is big.
     */
    private static List<Integer> best(List<Integer> flowOrder, List<int[]> flows) {
        if(flowOrder.size() > 7) {
            return flowOrder;
        }
        List<Integer> best = new ArrayList<>(flowOrder);
        long[] bestCost = {cost(flowOrder, flows)};
        permute(new ArrayList<>(flowOrder), 0, flows, best, bestCost);
        return best;
    }

    private static void permute(List<Integer> order, int from, List<int[]> flows, List<Integer> best, long[] bestCost) {
        if(from == order.size()) {
            long c = cost(order, flows);
            if(c < bestCost[0]) {
                bestCost[0] = c;
                best.clear();
                best.addAll(order);
            }
            return;
        }
        for(int i = from; i < order.size(); i++) {
            java.util.Collections.swap(order, from, i);
            permute(order, from + 1, flows, best, bestCost);
            java.util.Collections.swap(order, from, i);
        }
    }

    /** Figures gone over (weighs most), then connections drawn right to left. */
    private static long cost(List<Integer> order, List<int[]> flows) {
        long cost = 0;
        for(int[] f : flows) {
            int a = order.indexOf(f[0]);
            int b = order.indexOf(f[1]);
            cost += 100L * (Math.abs(a - b) - 1) + (a > b ? 1 : 0);
        }
        return cost;
    }

    private static int find(int[] root, int v) {
        while(root[v] != v) {
            root[v] = root[root[v]];
            v = root[v];
        }
        return v;
    }

    /** A link seen from one end: the figure at the other end, and where it is attached at each end (from the middles). */
    private record Port(int other, double self, double far) {
    }

    /**
     * The layered layout itself, on figures with no same-row connections; ports: for each
     * edge, where it is attached along its from and its to (from their middles).
     */
    private static Placement core(List<Node> nodes, List<Edge> edges, List<double[]> ports, boolean across, double rowLimit) {
        int n = nodes.size();
        // sizes as seen by the layout: across, a row's "width" is the figures' heights
        int[] w = new int[n];
        int[] h = new int[n];
        for(int i = 0; i < n; i++) {
            w[i] = across ? nodes.get(i).height() : nodes.get(i).width();
            h[i] = across ? nodes.get(i).width() : nodes.get(i).height();
        }
        List<int[]> links = acyclic(n, edges);
        int[] band = new int[n];
        for(int i = 0; i < n; i++) {
            band[i] = nodes.get(i).band();
        }
        int[] layer = banded(n, links, band);
        double[] current = new double[n];
        double[] depth = new double[n];
        for(int i = 0; i < n; i++) {
            current[i] = across ? nodes.get(i).y() : nodes.get(i).x();
            depth[i] = across ? nodes.get(i).x() : nodes.get(i).y();
        }
        wrap(layer, links, w, rowLimit, current, depth);

        // a point in each row a connection crosses
        List<Integer> layerOf = new ArrayList<>();
        List<Integer> widthOf = new ArrayList<>();
        for(int i = 0; i < n; i++) {
            layerOf.add(layer[i]);
            widthOf.add(w[i]);
        }
        // where each figure is now, across the rows (NaN: unknown); a point on a link: in between its ends
        List<Double> hint = new ArrayList<>();
        for(int i = 0; i < n; i++) {
            hint.add(across ? nodes.get(i).y() : nodes.get(i).x());
        }
        List<double[]> segments = new ArrayList<>(); // from, to, port at from, port at to
        java.util.Map<Long, List<Integer>> chains = new java.util.HashMap<>(); // the points of each link, from its top
        for(int[] link : links) {
            // link: from, to, the edge it comes from; turned round when its from is the edge's to
            boolean turnedRound = edges.get(link[2]).from() != link[0];
            double portFrom = ports.get(link[2])[turnedRound ? 1 : 0];
            double portTo = ports.get(link[2])[turnedRound ? 0 : 1];
            int from = link[0];
            double at = portFrom;
            List<Integer> chain = new ArrayList<>();
            for(int l = layer[link[0]] + 1; l < layer[link[1]]; l++) {
                int dummy = layerOf.size();
                layerOf.add(l);
                widthOf.add(DUMMY);
                double share = (double)(l - layer[link[0]]) / (layer[link[1]] - layer[link[0]]);
                hint.add(hint.get(link[0]) + (hint.get(link[1]) - hint.get(link[0])) * share);
                segments.add(new double[] {from, dummy, at, 0});
                chain.add(dummy);
                from = dummy;
                at = 0;
            }
            segments.add(new double[] {from, link[1], at, portTo});
            chains.put((long)link[0] * n + link[1], chain);
        }
        int total = layerOf.size();
        int layers = 0;
        for(int l : layerOf) {
            layers = Math.max(layers, l + 1);
        }
        List<List<Port>> up = new ArrayList<>();
        List<List<Port>> down = new ArrayList<>();
        for(int i = 0; i < total; i++) {
            up.add(new ArrayList<>());
            down.add(new ArrayList<>());
        }
        for(double[] seg : segments) {
            int a = (int)seg[0];
            int b = (int)seg[1];
            down.get(a).add(new Port(b, seg[2], seg[3]));
            up.get(b).add(new Port(a, seg[3], seg[2]));
        }

        // first order: where the figures are now when known, else as met going through the links from the first figure
        List<List<Integer>> rows = new ArrayList<>();
        for(int l = 0; l < layers; l++) {
            rows.add(new ArrayList<>());
        }
        boolean[] seen = new boolean[total];
        for(int start = 0; start < total; start++) {
            if(seen[start]) {
                continue;
            }
            Deque<Integer> todo = new ArrayDeque<>(List.of(start));
            seen[start] = true;
            while(!todo.isEmpty()) {
                int at = todo.poll();
                rows.get(layerOf.get(at)).add(at);
                for(List<Port> next : List.of(down.get(at), up.get(at))) {
                    for(Port link : next) {
                        int other = link.other();
                        if(!seen[other]) {
                            seen[other] = true;
                            todo.add(other);
                        }
                    }
                }
            }
        }

        if(hint.stream().noneMatch(v -> v.isNaN())) {
            for(List<Integer> row : rows) {
                row.sort(Comparator.comparingDouble(hint::get));
            }
        }

        // fewer crossings: each figure at the average place of what it is linked to, sweeping down then up;
        // an order replaces the first one only when it has fewer crossings
        int[] position = new int[total];
        positions(rows, position);
        List<List<Integer>> best = copy(rows);
        // a port's place in its row's order: the figure's place, a little to the side its port is on
        double[] spread = new double[total];
        for(int v = 0; v < total; v++) {
            spread[v] = 0.9 / Math.max(1, widthOf.get(v));
        }
        int bestCrossings = crossings(rows, down, position, spread);
        for(int sweep = 0; sweep < SWEEPS && bestCrossings > 0; sweep++) {
            boolean downwards = sweep % 2 == 0;
            for(int k = 1; k < layers; k++) {
                int l = downwards ? k : layers - 1 - k;
                List<List<Port>> by = downwards ? up : down;
                List<Integer> row = rows.get(l);
                double[] key = new double[total];
                for(int v : row) {
                    List<Port> linked = by.get(v);
                    if(linked.isEmpty()) {
                        key[v] = position[v];
                    }
                    else {
                        // the median is steadier than the mean
                        double[] at = linked.stream().mapToDouble(o -> position[o.other()] + o.far() * spread[o.other()]).sorted().toArray();
                        key[v] = at.length % 2 == 1 ? at[at.length / 2] : (at[at.length / 2 - 1] + at[at.length / 2]) / 2;
                    }
                }
                // ties: swap every other sweep, so equal figures can change places
                boolean swapTies = sweep % 4 >= 2;
                row.sort((a, b) -> {
                    int c = Double.compare(key[a], key[b]);
                    return c != 0 ? c : swapTies ? Integer.compare(position[b], position[a]) : Integer.compare(position[a], position[b]);
                });
                for(int i = 0; i < row.size(); i++) {
                    position[row.get(i)] = i;
                }
            }
            int now = crossings(rows, down, position, spread);
            if(now < bestCrossings) {
                bestCrossings = now;
                best = copy(rows);
            }
        }
        rows = best;
        positions(rows, position);

        // across each row: packed, then each figure pulled under the middle of what it is linked to
        double[] centre = new double[total];
        for(List<Integer> row : rows) {
            double at = 0;
            for(int v : row) {
                centre[v] = at + widthOf.get(v) / 2.0;
                at += widthOf.get(v) + GAP;
            }
        }
        for(int round = 0; round < 8; round++) {
            for(int k = 0; k < layers; k++) {
                int l = round % 2 == 0 ? k : layers - 1 - k;
                List<Integer> row = rows.get(l);
                double[] wanted = new double[row.size()];
                for(int i = 0; i < row.size(); i++) {
                    int v = row.get(i);
                    List<Port> linked = new ArrayList<>(up.get(v));
                    linked.addAll(down.get(v));
                    // its port under (or over) the other end's port
                    wanted[i] = linked.isEmpty() ? centre[v]
                            : linked.stream().mapToDouble(o -> centre[o.other()] + o.far() - o.self()).average().orElse(centre[v]);
                }
                place(row, wanted, widthOf, centre);
            }
        }
        double min = Double.MAX_VALUE;
        for(int v = 0; v < total; v++) {
            min = Math.min(min, centre[v] - widthOf.get(v) / 2.0);
        }

        // down the rows: each as tall as its tallest figure
        int[] top = new int[layers];
        int at = 0;
        for(int l = 0; l < layers; l++) {
            top[l] = at;
            int tallest = 0;
            for(int v : rows.get(l)) {
                if(v < n) {
                    tallest = Math.max(tallest, h[v]);
                }
            }
            at += tallest + ROW_GAP;
        }
        int[] rowHeight = new int[layers];
        for(int l = 0; l < layers; l++) {
            rowHeight[l] = (l + 1 < layers ? top[l + 1] : at) - ROW_GAP - top[l];
        }
        int[] x = new int[n];
        int[] y = new int[n];
        int width = 0;
        int height = 0;
        for(int v = 0; v < n; v++) {
            int along = (int)Math.round(centre[v] - w[v] / 2.0 - min);
            int l = layerOf.get(v);
            int down2 = top[l] + (rowHeight[l] - h[v]) / 2; // centred in its row
            x[v] = across ? down2 : along;
            y[v] = across ? along : down2;
            width = Math.max(width, x[v] + nodes.get(v).width());
            height = Math.max(height, y[v] + nodes.get(v).height());
        }
        // each edge's points: its link's (turned round when the link was)
        int[][][] bends = new int[edges.size()][][];
        for(int k = 0; k < edges.size(); k++) {
            Edge e = edges.get(k);
            List<Integer> chain = chains.get((long)e.from() * n + e.to());
            boolean reversed = false;
            if(chain == null) {
                chain = chains.get((long)e.to() * n + e.from());
                reversed = true;
            }
            List<Integer> points = chain == null ? List.of() : new ArrayList<>(chain);
            if(reversed) {
                java.util.Collections.reverse(points);
            }
            bends[k] = new int[points.size()][];
            for(int j = 0; j < points.size(); j++) {
                int d = points.get(j);
                int along = (int)Math.round(centre[d] - min);
                int l = layerOf.get(d);
                int down2 = top[l] + rowHeight[l] / 2;
                bends[k][j] = across ? new int[] {down2, along} : new int[] {along, down2};
            }
        }
        return new Placement(x, y, width, height, bends);
    }

    /**
     * Rows longer than the limit (of 4 figures or more) wrap: a new row is made just below,
     * the rows below moving down one, and figures move into it (those pointing to nothing
     * first, then the lowest and rightmost where they are now) until both are about as long.
     */
    private static void wrap(int[] layer, List<int[]> links, int[] w, double limit, double[] along, double[] depth) {
        int n = layer.length;
        List<List<Integer>> out = new ArrayList<>();
        for(int i = 0; i < n; i++) {
            out.add(new ArrayList<>());
        }
        for(int[] l : links) {
            out.get(l[0]).add(l[1]);
        }
        for(int l = 0; ; l++) {
            int max = -1;
            for(int v : layer) {
                max = Math.max(max, v);
            }
            if(l > max) {
                return;
            }
            List<Integer> row = new ArrayList<>();
            double total = -GAP;
            for(int v = 0; v < n; v++) {
                if(layer[v] == l) {
                    row.add(v);
                    total += w[v] + GAP;
                }
            }
            if(total <= limit || row.size() < 4) {
                continue;
            }
            // as many rows as it takes, each about as long: this one keeps its share, the rest go below
            double rows = Math.ceil(total / limit);
            double keep = total / rows + GAP;
            row.sort(Comparator.<Integer>comparingInt(v -> out.get(v).size())
                    .thenComparing(Comparator.<Integer>comparingDouble(v -> Double.isNaN(depth[v]) ? 0 : Math.round(depth[v] / 10.0)).reversed())
                    .thenComparing(Comparator.<Integer>comparingDouble(v -> Double.isNaN(along[v]) ? v : along[v]).reversed()));
            List<Integer> moving = new ArrayList<>();
            int kept = row.size();
            for(int v : row) {
                if(total <= keep || kept <= 1) {
                    break;
                }
                moving.add(v);
                total -= w[v] + GAP;
                kept--;
            }
            if(moving.isEmpty()) {
                continue;
            }
            for(int v = 0; v < n; v++) {
                if(layer[v] > l) {
                    layer[v]++;
                }
            }
            for(int v : moving) {
                layer[v] = l + 1;
            }
            // what a moved figure points to stays below it
            for(int v : moving) {
                push(v, l + 1, layer, out);
            }
        }
    }

    /** Moves the figure down to the row, and what it points to below it. */
    private static void push(int v, int to, int[] layer, List<List<Integer>> out) {
        Deque<Integer> todo = new ArrayDeque<>(List.of(v));
        layer[v] = Math.max(layer[v], to);
        while(!todo.isEmpty()) {
            int at = todo.pop();
            for(int next : out.get(at)) {
                if(layer[next] <= layer[at]) {
                    layer[next] = layer[at] + 1;
                    todo.push(next);
                }
            }
        }
    }

    /**
     * Places the row's figures as near their wanted centres as they can be, in their order,
     * never closer than GAP: the classic way of merging blocks that push against each other.
     */
    private static void place(List<Integer> row, double[] wanted, List<Integer> widthOf, double[] centre) {
        int m = row.size();
        // blocks of figures pushed together: each at the average of what its figures want
        List<int[]> blocks = new ArrayList<>(); // [first, last]
        List<Double> starts = new ArrayList<>();
        double[] offset = new double[m]; // a figure's centre from its block's start
        for(int i = 0; i < m; i++) {
            blocks.add(new int[] {i, i});
            offset[i] = widthOf.get(row.get(i)) / 2.0;
            starts.add(wanted[i] - offset[i]);
            while(blocks.size() > 1) {
                int last = blocks.size() - 1;
                int[] prev = blocks.get(last - 1);
                double prevEnd = starts.get(last - 1) + end(prev, row, widthOf);
                if(prevEnd + GAP <= starts.get(last)) {
                    break;
                }
                // merge: the later block follows the earlier one, placed at the average wanted start
                int[] cur = blocks.remove(last);
                starts.remove(last);
                double shift = end(prev, row, widthOf) + GAP;
                for(int j = cur[0]; j <= cur[1]; j++) {
                    offset[j] += shift;
                }
                prev[1] = cur[1];
                double sum = 0;
                for(int j = prev[0]; j <= prev[1]; j++) {
                    sum += wanted[j] - offset[j];
                }
                starts.set(last - 1, sum / (prev[1] - prev[0] + 1));
            }
        }
        for(int b = 0; b < blocks.size(); b++) {
            for(int j = blocks.get(b)[0]; j <= blocks.get(b)[1]; j++) {
                centre[row.get(j)] = starts.get(b) + offset[j];
            }
        }
    }

    /** The width of a block, from the start of its first figure to the end of its last. */
    private static double end(int[] block, List<Integer> row, List<Integer> widthOf) {
        double width = 0;
        for(int j = block[0]; j <= block[1]; j++) {
            width += widthOf.get(row.get(j)) + (j > block[0] ? GAP : 0);
        }
        return width;
    }

    /** The links without cycles (one connection of each cycle turned round) and without doubles: from, to, the edge's index. */
    private static List<int[]> acyclic(int n, List<Edge> edges) {
        List<List<int[]>> out = new ArrayList<>(); // [to, edge index]
        for(int i = 0; i < n; i++) {
            out.add(new ArrayList<>());
        }
        for(int k = 0; k < edges.size(); k++) {
            Edge e = edges.get(k);
            if(e.from() != e.to() && !e.weak() && out.get(e.from()).stream().noneMatch(o -> o[0] == e.to())) {
                out.get(e.from()).add(new int[] {e.to(), k});
            }
        }
        // depth first from the figures nothing points to: a link back to a figure being visited closes a cycle
        int[] state = new int[n]; // 0 new, 1 visiting, 2 done
        List<int[]> result = new ArrayList<>();
        boolean[] pointedTo = new boolean[n];
        for(Edge e : edges) {
            if(e.from() != e.to() && !e.weak()) {
                pointedTo[e.to()] = true;
            }
        }
        List<Integer> starts = new ArrayList<>();
        for(int i = 0; i < n; i++) {
            if(!pointedTo[i]) {
                starts.add(i);
            }
        }
        for(int i = 0; i < n; i++) {
            starts.add(i);
        }
        java.util.Set<Long> kept = new java.util.HashSet<>();
        for(int start : starts) {
            if(state[start] != 0) {
                continue;
            }
            Deque<int[]> stack = new ArrayDeque<>(); // [node, next link index]
            stack.push(new int[] {start, 0});
            state[start] = 1;
            while(!stack.isEmpty()) {
                int[] top = stack.peek();
                List<int[]> next = out.get(top[0]);
                if(top[1] >= next.size()) {
                    state[top[0]] = 2;
                    stack.pop();
                    continue;
                }
                int[] edge = next.get(top[1]++);
                int to = edge[0];
                int from = top[0];
                if(state[to] == 1) {
                    from = to; // back to a figure being visited: turned round
                    to = top[0];
                }
                else if(state[to] == 0) {
                    state[to] = 1;
                    stack.push(new int[] {to, 0});
                }
                if(kept.add((long)from * n + to) && !kept.contains((long)to * n + from)) {
                    result.add(new int[] {from, to, edge[1]});
                }
            }
        }
        return result;
    }

    /**
     * Each figure's row, band by band: each band's figures get rows of their own (laid out with
     * the links inside the band), below the bands above. Figures with no band go below what
     * points to them (or just above what they point to); a figure below one pointing to it
     * after all is moved down.
     */
    private static int[] banded(int n, List<int[]> links, int[] band) {
        java.util.TreeSet<Integer> bands = new java.util.TreeSet<>();
        for(int b : band) {
            if(b >= 0) {
                bands.add(b);
            }
        }
        if(bands.size() < 2) {
            return layers(n, links);
        }
        int[] layer = new int[n];
        int offset = 0;
        for(int b : bands) {
            List<Integer> members = new ArrayList<>();
            for(int i = 0; i < n; i++) {
                if(band[i] == b) {
                    members.add(i);
                }
            }
            List<int[]> inside = new ArrayList<>();
            for(int[] l : links) {
                if(band[l[0]] == b && band[l[1]] == b) {
                    inside.add(new int[] {members.indexOf(l[0]), members.indexOf(l[1])});
                }
            }
            int[] local = layers(members.size(), inside);
            int rows = 0;
            for(int i = 0; i < members.size(); i++) {
                layer[members.get(i)] = offset + local[i];
                rows = Math.max(rows, local[i] + 1);
            }
            offset += rows;
        }
        // the others, in the links' order; anything above what points to it moves down
        List<List<Integer>> in = new ArrayList<>();
        List<List<Integer>> out = new ArrayList<>();
        for(int i = 0; i < n; i++) {
            in.add(new ArrayList<>());
            out.add(new ArrayList<>());
        }
        for(int[] l : links) {
            out.get(l[0]).add(l[1]);
            in.get(l[1]).add(l[0]);
        }
        List<Integer> order = topological(n, in, out);
        for(int v : order) {
            int lowest = 0;
            for(int from : in.get(v)) {
                lowest = Math.max(lowest, layer[from] + 1);
            }
            layer[v] = band[v] < 0 ? lowest : Math.max(layer[v], lowest);
        }
        for(int k = order.size() - 1; k >= 0; k--) {
            int v = order.get(k);
            if(band[v] < 0 && in.get(v).isEmpty() && !out.get(v).isEmpty()) {
                int highest = Integer.MAX_VALUE;
                for(int to : out.get(v)) {
                    highest = Math.min(highest, layer[to]);
                }
                layer[v] = Math.max(layer[v], highest - 1);
            }
        }
        compact(layer);
        return layer;
    }

    /** The figures in the links' order (each after all pointing to it). */
    private static List<Integer> topological(int n, List<List<Integer>> in, List<List<Integer>> out) {
        int[] waiting = new int[n];
        Deque<Integer> ready = new ArrayDeque<>();
        for(int i = 0; i < n; i++) {
            waiting[i] = in.get(i).size();
            if(waiting[i] == 0) {
                ready.add(i);
            }
        }
        List<Integer> order = new ArrayList<>();
        while(!ready.isEmpty()) {
            int v = ready.poll();
            order.add(v);
            for(int to : out.get(v)) {
                if(--waiting[to] == 0) {
                    ready.add(to);
                }
            }
        }
        return order;
    }

    /** Closes up the rows left empty. */
    private static void compact(int[] layer) {
        if(layer.length == 0) {
            return;
        }
        int max = 0;
        for(int l : layer) {
            max = Math.max(max, l);
        }
        int[] shift = new int[max + 1];
        boolean[] used = new boolean[max + 1];
        for(int l : layer) {
            used[l] = true;
        }
        int gaps = 0;
        for(int l = 0; l <= max; l++) {
            if(!used[l]) {
                gaps++;
            }
            shift[l] = gaps;
        }
        for(int i = 0; i < layer.length; i++) {
            layer[i] -= shift[layer[i]];
        }
    }

    /**
     * Each figure's row: below everything pointing to it (the longest path from the top), then
     * a figure nothing points to moves down to just above the highest figure it points to.
     */
    private static int[] layers(int n, List<int[]> links) {
        List<List<Integer>> in = new ArrayList<>();
        List<List<Integer>> out = new ArrayList<>();
        for(int i = 0; i < n; i++) {
            in.add(new ArrayList<>());
            out.add(new ArrayList<>());
        }
        for(int[] l : links) {
            out.get(l[0]).add(l[1]);
            in.get(l[1]).add(l[0]);
        }
        int[] layer = new int[n];
        int[] waiting = new int[n];
        Deque<Integer> ready = new ArrayDeque<>();
        for(int i = 0; i < n; i++) {
            waiting[i] = in.get(i).size();
            if(waiting[i] == 0) {
                ready.add(i);
            }
        }
        List<Integer> order = new ArrayList<>();
        while(!ready.isEmpty()) {
            int v = ready.poll();
            order.add(v);
            for(int to : out.get(v)) {
                layer[to] = Math.max(layer[to], layer[v] + 1);
                if(--waiting[to] == 0) {
                    ready.add(to);
                }
            }
        }
        // the figures pointing only down move down to their targets, the deepest first
        for(int k = order.size() - 1; k >= 0; k--) {
            int v = order.get(k);
            if(in.get(v).isEmpty() && !out.get(v).isEmpty()) {
                int highest = Integer.MAX_VALUE;
                for(int to : out.get(v)) {
                    highest = Math.min(highest, layer[to]);
                }
                layer[v] = Math.max(layer[v], highest - 1);
            }
        }
        // rows left empty are closed up
        int max = 0;
        for(int l : layer) {
            max = Math.max(max, l);
        }
        int[] shift = new int[max + 1];
        boolean[] used = new boolean[max + 1];
        for(int l : layer) {
            used[l] = true;
        }
        int gaps = 0;
        for(int l = 0; l <= max; l++) {
            if(!used[l]) {
                gaps++;
            }
            shift[l] = gaps;
        }
        for(int i = 0; i < n; i++) {
            layer[i] -= shift[layer[i]];
        }
        return layer;
    }

    private static void positions(List<List<Integer>> rows, int[] position) {
        for(List<Integer> row : rows) {
            for(int i = 0; i < row.size(); i++) {
                position[row.get(i)] = i;
            }
        }
    }

    private static List<List<Integer>> copy(List<List<Integer>> rows) {
        List<List<Integer>> result = new ArrayList<>();
        for(List<Integer> row : rows) {
            result.add(new ArrayList<>(row));
        }
        return result;
    }

    /** How many connections cross between each row and the next. */
    private static int crossings(List<List<Integer>> rows, List<List<Port>> down, int[] position, double[] spread) {
        int count = 0;
        for(List<Integer> row : rows) {
            List<double[]> pairs = new ArrayList<>();
            for(int v : row) {
                for(Port link : down.get(v)) {
                    pairs.add(new double[] {position[v] + link.self() * spread[v], position[link.other()] + link.far() * spread[link.other()]});
                }
            }
            for(int i = 0; i < pairs.size(); i++) {
                for(int j = i + 1; j < pairs.size(); j++) {
                    double[] a = pairs.get(i);
                    double[] b = pairs.get(j);
                    if((a[0] - b[0]) * (a[1] - b[1]) < 0) {
                        count++;
                    }
                }
            }
        }
        return count;
    }
}
