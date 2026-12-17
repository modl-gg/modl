package gg.modl.minecraft.modded.adapter;

import org.junit.jupiter.api.Tag;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Tag(BootstrapsTheGame.TAG)
public @interface BootstrapsTheGame {
    String TAG = "bootstraps-the-game";
}
