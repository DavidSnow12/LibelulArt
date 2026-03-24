package com.animation.libelulart.test;

public final class TestProviderConfig {

    private static volatile String failOnOpenDocumentId;
    private static volatile String failOnOpenDisplayName;

    private TestProviderConfig() {}

    public static void reset() {
        failOnOpenDocumentId = null;
        failOnOpenDisplayName = null;
    }

    public static void setFailOnOpenDocumentId(String documentId) {
        failOnOpenDocumentId = documentId;
    }

    public static void setFailOnOpenDisplayName(String displayName) {
        failOnOpenDisplayName = displayName;
    }

    public static boolean shouldFailOnOpen(String documentId, String displayName) {
        return (failOnOpenDocumentId != null && failOnOpenDocumentId.equals(documentId))
            || (failOnOpenDisplayName != null && failOnOpenDisplayName.equals(displayName));
    }
}
