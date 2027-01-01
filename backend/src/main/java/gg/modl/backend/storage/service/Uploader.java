package gg.modl.backend.storage.service;

public sealed interface Uploader {
    record Visitor(String clientNetwork) implements Uploader {
    }

    record Staff(String account) implements Uploader {
    }
}
