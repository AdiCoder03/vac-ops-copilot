package io.vacops.copilot;

import io.vacops.ports.SopSearchPort;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Deterministic lexical retriever over versioned Markdown SOP files.
 * Needs no external vector database so retrieval is reproducible and auditable.
 */
public class MarkdownSopRetriever implements SopSearchPort {

    private static final Pattern SOP_ID = Pattern.compile("(SOP-VAC-\\d{3})");
    private final List<SopDocument> documents;

    public MarkdownSopRetriever(Path sopsDir) {
        this.documents = loadDocuments(sopsDir);
    }

    public MarkdownSopRetriever(List<SopDocument> documents) {
        this.documents = List.copyOf(documents);
    }

    private static List<SopDocument> loadDocuments(Path dir) {
        if (dir == null || !Files.isDirectory(dir)) {
            return List.of();
        }
        List<SopDocument> loaded = new ArrayList<>();
        try (Stream<Path> paths = Files.list(dir)) {
            paths.filter(p -> p.getFileName().toString().endsWith(".md"))
                    .sorted()
                    .forEach(p -> {
                        try {
                            String content = Files.readString(p);
                            String filename = p.getFileName().toString();
                            Matcher m = SOP_ID.matcher(filename + "\n" + content);
                            String id = m.find() ? m.group(1) : filename;
                            String title = content.lines()
                                    .filter(l -> l.startsWith("# "))
                                    .findFirst()
                                    .map(l -> l.substring(2).trim())
                                    .orElse(id);
                            loaded.add(new SopDocument(id, title, content));
                        } catch (IOException ignored) {
                            // Skip unreadable file
                        }
                    });
        } catch (IOException ignored) {
            return List.of();
        }
        return List.copyOf(loaded);
    }

    @Override
    public List<SopDocument> search(String query, int topK) {
        Set<String> terms = tokenize(query);
        if (terms.isEmpty()) {
            return documents.stream().limit(topK).toList();
        }
        return documents.stream()
                .map(doc -> new ScoredDoc(doc, score(doc, terms)))
                .sorted(Comparator.comparingInt(ScoredDoc::score).reversed()
                        .thenComparing(sd -> sd.doc().id()))
                .limit(topK)
                .map(ScoredDoc::doc)
                .toList();
    }

    @Override
    public List<SopDocument> allDocuments() {
        return documents;
    }

    private int score(SopDocument doc, Set<String> terms) {
        String hay = (doc.id() + " " + doc.title() + " " + doc.content()).toLowerCase(Locale.ROOT);
        int hits = 0;
        for (String term : terms) {
            if (hay.contains(term)) {
                hits += doc.title().toLowerCase(Locale.ROOT).contains(term) ? 3 : 1;
            }
        }
        return hits;
    }

    private Set<String> tokenize(String text) {
        if (text == null) {
            return Set.of();
        }
        Set<String> out = new HashSet<>();
        Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^a-z0-9-]+"))
                .filter(t -> t.length() >= 3)
                .forEach(out::add);
        return out;
    }

    private record ScoredDoc(SopDocument doc, int score) {}
}
