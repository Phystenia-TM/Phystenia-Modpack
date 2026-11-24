package ru.nikkey.explosionopt;

import net.minecraft.world.entity.item.PrimedTnt;

/** Implemented by PrimedTnt through PrimedTntMixin. */
public interface MergeableTnt {
    int explosionopt$getCount();

    /** Adds {@code other}'s TNT to this one and discards {@code other}. */
    void explosionopt$absorb(PrimedTnt other);
}
