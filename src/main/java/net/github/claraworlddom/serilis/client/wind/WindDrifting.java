package net.github.claraworlddom.serilis.client.wind;

/** Implemented by every particle (mixin): drift with the wind before its own tick. */
public interface WindDrifting {
    void serilis$drift(ParticleWind wind);
}
