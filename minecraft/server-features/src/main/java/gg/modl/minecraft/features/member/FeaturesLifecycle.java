package gg.modl.minecraft.features.member;

import gg.modl.minecraft.features.AbstractServerFeatures;

public interface FeaturesLifecycle<F extends AbstractServerFeatures> {
    void started(F features);

    void stopped();

    static <F extends AbstractServerFeatures> FeaturesLifecycle<F> none() {
        return new FeaturesLifecycle<F>() {
            @Override
            public void started(F features) {
            }

            @Override
            public void stopped() {
            }
        };
    }
}
