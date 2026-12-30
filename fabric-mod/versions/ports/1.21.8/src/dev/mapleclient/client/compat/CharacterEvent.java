package dev.mapleclient.client.compat;

/** What 1.21.9 calls a CharacterEvent. */
public record CharacterEvent(char character, int modifiers) {
    public String codepointAsString() { return String.valueOf(character); }
}
