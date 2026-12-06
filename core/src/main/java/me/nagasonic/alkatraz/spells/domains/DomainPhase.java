package me.nagasonic.alkatraz.spells.domains;

/** Lifecycle of a domain. Held until upkeep fails, then all tiles are restored at once. */
public enum DomainPhase {
    EXPANDING, HOLDING, END
}
