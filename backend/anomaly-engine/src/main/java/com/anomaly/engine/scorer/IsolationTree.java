package com.anomaly.engine.scorer;

import java.util.Random;

/**
 * A single Isolation Tree — a binary tree that recursively partitions
 * a feature space using random axis-aligned splits.
 *
 * Build algorithm:
 *   1. Pick a random feature dimension q
 *   2. Pick a random split point p between min(q) and max(q) in the current data
 *   3. Recurse on left (x[q] < p) and right (x[q] >= p) subsets
 *   4. Stop when only 1 point remains (isolated) or max depth is reached
 *
 * The path length to isolate a point x is the depth at which x reaches a leaf.
 * Anomalies are isolated in very few splits; normal points require many.
 */
class IsolationTree {

    private final Node root;

    IsolationTree(double[][] data, int currentDepth, int maxDepth, Random random) {
        this.root = buildTree(data, currentDepth, maxDepth, random);
    }

    /**
     * Recursively build the isolation tree.
     *
     * @param data         Points to partition at this level
     * @param depth        Current recursion depth
     * @param maxDepth     Hard stop to prevent infinite recursion on duplicate points
     * @param random       Shared random source (caller manages seeding)
     */
    private Node buildTree(double[][] data, int depth, int maxDepth, Random random) {
        // Leaf conditions: isolated point, hit max depth, or all points identical
        if (data.length <= 1 || depth >= maxDepth) {
            return new LeafNode(data.length);
        }

        int features = data[0].length;

        // Try random features until we find one with variance (non-degenerate split)
        for (int attempt = 0; attempt < features * 2; attempt++) {
            int featureIdx = random.nextInt(features);

            double min = Double.MAX_VALUE;
            double max = Double.MIN_VALUE;
            for (double[] point : data) {
                min = Math.min(min, point[featureIdx]);
                max = Math.max(max, point[featureIdx]);
            }

            if (max <= min) continue;  // All values identical — can't split here

            // Uniform random split value between [min, max)
            double splitValue = min + random.nextDouble() * (max - min);

            // Partition data into left and right subsets
            double[][] left  = partition(data, featureIdx, splitValue, true);
            double[][] right = partition(data, featureIdx, splitValue, false);

            // Recurse on both sides
            return new InternalNode(
                featureIdx, splitValue,
                buildTree(left,  depth + 1, maxDepth, random),
                buildTree(right, depth + 1, maxDepth, random)
            );
        }

        // All features have zero variance — treat as leaf
        return new LeafNode(data.length);
    }

    /**
     * Compute the path length to isolate point x in this tree.
     * If x reaches an external node (leaf) with size > 1, we add an adjustment
     * term c(size) to account for the "virtual" depth below the truncation point.
     *
     * @param x            Feature vector to score
     * @param currentDepth Depth counter (starts at 0 for root call)
     */
    double pathLength(double[] x, int currentDepth) {
        return pathLengthInternal(root, x, currentDepth);
    }

    private double pathLengthInternal(Node node, double[] x, int depth) {
        if (node instanceof LeafNode leaf) {
            // If the leaf contains multiple points (due to depth cutoff),
            // estimate the remaining path length using the BST formula
            if (leaf.size <= 1) return depth;
            return depth + averagePathLengthEstimate(leaf.size);
        }

        InternalNode internal = (InternalNode) node;

        if (x[internal.featureIdx] < internal.splitValue) {
            return pathLengthInternal(internal.left,  x, depth + 1);
        } else {
            return pathLengthInternal(internal.right, x, depth + 1);
        }
    }

    /**
     * Average path length estimate c(n) for a subtree of size n.
     * Same formula as in IsolationForestScorer.averagePathLength(n).
     */
    private double averagePathLengthEstimate(int n) {
        if (n <= 1) return 0.0;
        if (n == 2) return 1.0;
        return 2.0 * (Math.log(n - 1) + 0.5772156649) - (2.0 * (n - 1) / n);
    }

    private double[][] partition(double[][] data, int feature, double splitValue, boolean leftSide) {
        int count = 0;
        for (double[] point : data) {
            boolean goLeft = point[feature] < splitValue;
            if (goLeft == leftSide) count++;
        }

        double[][] result = new double[count][];
        int i = 0;
        for (double[] point : data) {
            boolean goLeft = point[feature] < splitValue;
            if (goLeft == leftSide) result[i++] = point;
        }
        return result;
    }

    // ── Node types ──────────────────────────────────────────────────────────

    private sealed interface Node permits InternalNode, LeafNode {}

    private record InternalNode(
        int    featureIdx,
        double splitValue,
        Node   left,
        Node   right
    ) implements Node {}

    private record LeafNode(int size) implements Node {}
}
