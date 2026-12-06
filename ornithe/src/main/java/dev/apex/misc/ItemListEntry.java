package dev.apex.misc;

public final class ItemListEntry {
    public int seen;
    public int tinted = -1;
    public final int[] colors = new int[4];
    public final int[] lists = new int[4];
    public final int[] vFirst = {-1, -1, -1, -1};
    public final int[] vCount = new int[4];
    public int n;
}
