package dev.locallogistics.compat;

import com.hollingsworth.arsnouveau.api.source.ISourceTile;

/** A block of Ars Nouveau that holds source, asked the way later versions of Ars Nouveau ask. */
public record SourceJar(ISourceTile tile) {
    public int getSource() {
        return tile.getSource();
    }

    boolean canExtract() {
        return tile.getSource() > 0;
    }

    boolean canReceive() {
        return tile.getSource() < tile.getMaxSource();
    }

    int extractSource(int max, boolean simulate) {
        int got = Math.max(0, Math.min(max, tile.getSource()));
        if (!simulate && got > 0) {
            tile.removeSource(got);
        }
        return got;
    }

    public int receiveSource(int max, boolean simulate) {
        int got = Math.max(0, Math.min(max, tile.getMaxSource() - tile.getSource()));
        if (!simulate && got > 0) {
            tile.addSource(got);
        }
        return got;
    }
}
