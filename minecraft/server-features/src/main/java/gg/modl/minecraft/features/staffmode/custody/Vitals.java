package gg.modl.minecraft.features.staffmode.custody;

import lombok.Value;

@Value
public class Vitals {
    private static final int FIELD_COUNT = 7;

    int totalExperience;
    int level;
    float experience;
    double health;
    int foodLevel;
    float saturation;
    float exhaustion;

    public static Vitals of(int totalExperience, int level, float experience, double health, int foodLevel,
                            float saturation, float exhaustion) {
        return new Vitals(Math.max(0, totalExperience), Math.max(0, level), Math.min(1f, Math.max(0f, experience)),
                health, foodLevel, saturation, exhaustion);
    }

    public boolean hasSameExperienceAs(Vitals current) {
        return totalExperience == current.totalExperience && level == current.level
                && Float.compare(experience, current.experience) == 0;
    }

    public String write() {
        return totalExperience + " " + level + " " + experience + " " + health + " " + foodLevel + " " + saturation
                + " " + exhaustion;
    }

    public static Vitals read(String text) throws BelongingsException {
        String[] fields = text.split(" ");
        if (fields.length != FIELD_COUNT) throw new BelongingsException("The saved player state is malformed");
        try {
            Vitals vitals = new Vitals(Integer.parseInt(fields[0]), Integer.parseInt(fields[1]),
                    Float.parseFloat(fields[2]), Double.parseDouble(fields[3]), Integer.parseInt(fields[4]),
                    Float.parseFloat(fields[5]), Float.parseFloat(fields[6]));
            return vitals.validated();
        } catch (NumberFormatException failure) {
            throw new BelongingsException("Could not read the saved player state", failure);
        }
    }

    public Vitals validated() throws BelongingsException {
        if (!isValid()) throw new BelongingsException("The player state is out of range");
        return this;
    }

    private boolean isValid() {
        return totalExperience >= 0 && level >= 0 && experience >= 0f && experience <= 1f
                && health > 0 && Double.isFinite(health)
                && Float.isFinite(saturation) && Float.isFinite(exhaustion);
    }
}
