package dev.apex.misc;

public interface RcStamp {
    long apex$last();

    void apex$setLast(long ns);

    boolean apex$deferred();

    void apex$setDeferred(boolean b);
}
