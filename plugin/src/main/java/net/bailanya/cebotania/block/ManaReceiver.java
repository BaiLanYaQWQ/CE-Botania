package net.bailanya.cebotania.block;

/** A target can be a CE block or a furniture instance in the same loaded world. */
interface ManaReceiver {
    long room();
    long insert(long amount);
}
