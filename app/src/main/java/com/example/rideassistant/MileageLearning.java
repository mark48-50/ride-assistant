package com.example.rideassistant;

/** Calibrates the existing fuel curve from two fills to the same full-tank level. */
final class MileageLearning {
    enum Refusal { TOO_LITTLE_RIDING, DOES_NOT_ADD_UP }
    static final class Evaluation {
        final Result learned;
        final Refusal refusal;
        Evaluation(Result learned, Refusal refusal) { this.learned = learned; this.refusal = refusal; }
    }
    static final class Result {
        final double measuredKmpl, kilometres, economyKmpl, fastKmpl;
        Result(double measured, double km, double economy, double fast) {
            measuredKmpl = measured;
            kilometres = km;
            economyKmpl = economy;
            fastKmpl = fast;
        }
    }

    static Result fromFullTanks(double economy, double fast, double km,
                                double estimatedLitres, double addedLitres) {
        return evaluate(economy, fast, km, estimatedLitres, addedLitres).learned;
    }

    static Evaluation evaluate(double economy, double fast, double km,
                               double estimatedLitres, double addedLitres) {
        if (!Double.isFinite(km) || km < 30 || !Double.isFinite(estimatedLitres)
                || estimatedLitres <= 0 || !Double.isFinite(addedLitres) || addedLitres < 0.5)
            return new Evaluation(null, Refusal.TOO_LITTLE_RIDING);
        double measured = km / addedLitres;
        if (!Double.isFinite(measured) || measured < 8 || measured > 150)
            return new Evaluation(null, Refusal.DOES_NOT_ADD_UP);
        double scale = estimatedLitres / addedLitres;
        return new Evaluation(new Result(round(measured), km,
                clamp(round(economy * scale)), clamp(round(fast * scale))), null);
    }

    private static double round(double value) { return Math.round(value * 10) / 10.0; }
    private static double clamp(double value) { return Math.max(5, Math.min(300, value)); }
}
