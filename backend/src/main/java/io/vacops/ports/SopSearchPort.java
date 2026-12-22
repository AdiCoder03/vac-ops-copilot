package io.vacops.ports;

import java.util.List;

public interface SopSearchPort {
    record SopDocument(String id, String title, String content) {}

    List<SopDocument> search(String query, int topK);

    List<SopDocument> allDocuments();
}
