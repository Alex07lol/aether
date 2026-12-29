package dev.aether.fabric.studio.blur;

/**
 * Computes normalized frame-blending weights matching upstream Tekno's Blur
 * ({@code src/common/weighting.cpp}) for the live config weighting preview graph.
 */
public final class BlurWeightingMath {

    private BlurWeightingMath() {}

    public static double[] computeWeights(BlurConfig cfg, int sampleCount) {
        int n = Math.max(2, Math.min(64, sampleCount));
        double[] w = new double[n];
        String mode = cfg.blurWeighting == null ? "equal" : cfg.blurWeighting;

        if (mode.contains(",")) {
            String[] parts = mode.split(",");
            for (int i = 0; i < Math.min(n, parts.length); i++) {
                try { w[i] = Math.max(0.0D, Double.parseDouble(parts[i].trim())); } catch (Exception ignored) {}
            }
            return normalize(w);
        }

        double[] bound = parseBound(cfg.advanced.blurWeightingGaussianBound);
        double std = Math.max(0.05D, cfg.advanced.blurWeightingGaussianStdDev);
        double mean = cfg.advanced.blurWeightingGaussianMean;

        for (int i = 0; i < n; i++) {
            double t = n == 1 ? 0.5D : i / (double) (n - 1);
            switch (mode) {
                case "gaussian_sym": {
                    double x = (t - 0.5D) * 2.0D * std;
                    w[i] = Math.exp(-0.5D * x * x);
                    break;
                }
                case "gaussian": {
                    double x = bound[0] + t * (bound[1] - bound[0]);
                    double d = (x - mean) / std;
                    w[i] = Math.exp(-0.5D * d * d);
                    break;
                }
                case "gaussian_reverse": {
                    double x = bound[0] + (1.0D - t) * (bound[1] - bound[0]);
                    double d = (x - mean) / std;
                    w[i] = Math.exp(-0.5D * d * d);
                    break;
                }
                case "vegas":
                    w[i] = 1.0D - Math.abs(2.0D * t - 1.0D) * 0.45D;
                    break;
                case "pyramid":
                    w[i] = 1.0D - Math.abs(2.0D * t - 1.0D);
                    break;
                case "ascending":
                    w[i] = (i + 1) / (double) n;
                    break;
                case "descending":
                    w[i] = (n - i) / (double) n;
                    break;
                default: // equal
                    w[i] = 1.0D;
                    break;
            }
        }
        return normalize(w);
    }

    private static double[] parseBound(String b) {
        try {
            String s = b.replace("[", "").replace("]", "").trim();
            String[] parts = s.split(",");
            if (parts.length == 2) {
                double a = Double.parseDouble(parts[0].trim());
                double c = Double.parseDouble(parts[1].trim());
                if (c > a) return new double[]{ a, c };
            }
        } catch (Exception ignored) {}
        return new double[]{ 0.0D, 2.0D };
    }

    private static double[] normalize(double[] w) {
        double max = 0.0D;
        for (double v : w) if (v > max) max = v;
        if (max <= 0.0D) {
            for (int i = 0; i < w.length; i++) w[i] = 1.0D;
            return w;
        }
        for (int i = 0; i < w.length; i++) w[i] /= max;
        return w;
    }
}
