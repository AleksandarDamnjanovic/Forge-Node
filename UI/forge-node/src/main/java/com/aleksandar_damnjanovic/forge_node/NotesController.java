package com.aleksandar_damnjanovic.forge_node;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Instance notes endpoint.
 * Persists plain UTF-8 notes inside AAU/script/notes/notes.txt (mounted at ./scripts/notes in Docker).
 */
@RestController
@RequestMapping("/api/notes")
public class NotesController {

	private static final String NOTES_REL_PATH = "AAU/script/notes/notes.txt";

	private Path resolveProjectRoot() {
		Path cwd = Paths.get("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && cwd != null; i++) {
			if (Files.isDirectory(cwd.resolve("AAU")) || Files.isDirectory(cwd.resolve("SHARED"))) {
				return cwd;
			}
			cwd = cwd.getParent();
		}
		return Paths.get("").toAbsolutePath().normalize();
	}

	private Path resolveNotesDir() {
		return resolveProjectRoot().resolve("AAU").resolve("script").resolve("notes");
	}

	private Path resolveNotesFile() {
		return resolveNotesDir().resolve("notes.txt");
	}

	@GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> getNotes() {
		Path notesFile = resolveNotesFile();
		if (!Files.isRegularFile(notesFile)) {
			Map<String, Object> resp = new LinkedHashMap<>();
			resp.put("ok", true);
			resp.put("exists", false);
			resp.put("content", "");
			resp.put("updatedAt", "");
			resp.put("path", NOTES_REL_PATH);
			return ResponseEntity.ok(resp);
		}

		try {
			String content = Files.readString(notesFile, StandardCharsets.UTF_8);
			String updatedAt = Files.getLastModifiedTime(notesFile).toInstant().toString();

			Map<String, Object> resp = new LinkedHashMap<>();
			resp.put("ok", true);
			resp.put("exists", true);
			resp.put("content", content);
			resp.put("updatedAt", updatedAt);
			resp.put("path", NOTES_REL_PATH);
			return ResponseEntity.ok(resp);
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"path", NOTES_REL_PATH,
					"error", "Failed to read notes: " + e.getMessage()
			));
		}
	}

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> saveNotes(@RequestBody(required = false) Map<String, Object> body) {
		String content = (body != null && body.get("content") != null)
				? String.valueOf(body.get("content"))
				: "";

		try {
			Path notesDir = resolveNotesDir();
			Files.createDirectories(notesDir);

			Path target = resolveNotesFile();
			Files.writeString(target, content, StandardCharsets.UTF_8);
			String updatedAt = Instant.now().toString();

			Map<String, Object> resp = new LinkedHashMap<>();
			resp.put("ok", true);
			resp.put("exists", true);
			resp.put("updatedAt", updatedAt);
			resp.put("path", NOTES_REL_PATH);
			return ResponseEntity.ok(resp);
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to save notes: " + e.getMessage()
			));
		}
	}

	@DeleteMapping(produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> deleteNotes() {
		try {
			Path notesFile = resolveNotesFile();
			Files.deleteIfExists(notesFile);
			return ResponseEntity.ok(Map.of(
					"ok", true,
					"exists", false,
					"path", NOTES_REL_PATH
			));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to delete notes file: " + e.getMessage()
			));
		}
	}
}
