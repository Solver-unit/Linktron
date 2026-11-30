package com.linktron.model;

public record Track(String name, String artist, int playCount, boolean loved) {
    public String key() {
        return (artist + "\u0000" + name).toLowerCase();
    }
}
