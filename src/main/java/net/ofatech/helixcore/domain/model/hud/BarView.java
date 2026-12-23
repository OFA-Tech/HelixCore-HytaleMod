package net.ofatech.helixcore.domain.model.hud;

/**
 * One bar to draw: an energy, or experience towards the next level.
 *
 * @param name what the bar measures, as shown
 * @param value how much there is now
 * @param max the most there can be
 */
public record BarView(String name, double value, double max) {

    /**
     * @return how full the bar is, from 0 to 1
     */
    public double fraction() {
        return max <= 0 ? 0 : Math.max(0, Math.min(1, value / max));
    }
}
