package kr.servermod.plot;

import java.util.UUID;

/** 부지 한 구획. 좌표 범위는 고정이고 소유자만 바뀐다. */
public class Plot {

    private final int id;

    private final int minX;
    private final int maxX;
    private final int minZ;
    private final int maxZ;

    private UUID owner;

    public Plot(int id, int minX, int maxX, int minZ, int maxZ) {
        this.id = id;
        this.minX = minX;
        this.maxX = maxX;
        this.minZ = minZ;
        this.maxZ = maxZ;
    }

    public int getId() {
        return id;
    }

    public int getMinX() {
        return minX;
    }

    public int getMaxX() {
        return maxX;
    }

    public int getMinZ() {
        return minZ;
    }

    public int getMaxZ() {
        return maxZ;
    }

    public UUID getOwner() {
        return owner;
    }

    public void setOwner(UUID owner) {
        this.owner = owner;
    }

    public boolean isOwned() {
        return owner != null;
    }

    public boolean isOwner(UUID uuid) {
        return owner != null && owner.equals(uuid);
    }

    public boolean contains(int x, int z) {
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
    }
}
