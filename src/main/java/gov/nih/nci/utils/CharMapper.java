package gov.nih.nci.utils;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Normalises property values: maps special Unicode symbols to plain ASCII per symbolmap.data,
 * collapses repeated spaces and trims.
 */
public class CharMapper {

	private static final String MAPFILE_NAME = "/symbolmap.data";

	private final Map<Integer, String> map = new HashMap<Integer, String>();

	public CharMapper() {
		try (InputStream is = getClass().getResourceAsStream(MAPFILE_NAME)) {
			if (is == null) {
				System.err.println("CharMapper: " + MAPFILE_NAME + " not found");
				return;
			}
			BufferedReader in = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
			String line;
			while ((line = in.readLine()) != null) {
				line = line.trim();
				if (line.isEmpty() || line.startsWith("#")) {
					continue;
				}
				// U+XXXX|target|char|name -- the target may itself contain '|', the name never does.
				int first = line.indexOf('|');
				int last = line.lastIndexOf('|');
				int secondLast = last > first ? line.lastIndexOf('|', last - 1) : -1;
				if (first < 0 || secondLast <= first || !line.startsWith("U+")) {
					System.err.println("CharMapper: skipping malformed line: " + line);
					continue;
				}
				map.put(Integer.parseInt(line.substring(2, first), 16), line.substring(first + 1, secondLast));
			}
		} catch (Exception e) {
			System.err.println(e);
		}
	}

	/** Normalises a non-definition property value. */
	public String fix(String val) {
		return fix(val, false);
	}

	/** Normalises a value; {@code definition} allows sentence spacing after '.', '!' or '?'. */
	public String fix(String val, boolean definition) {
		if (val == null) {
			return null;
		}
		StringBuilder buf = new StringBuilder();
		int index = 0;
		while (index < val.length()) {
			int cp = val.codePointAt(index);
			String re_val = map.get(cp);
			if (re_val != null) {
				buf.append(re_val);
			} else {
				buf.appendCodePoint(cp);
			}
			index += Character.charCount(cp);
		}
		return EditRules.collapseSpaces(buf.toString().trim(), definition);
	}

	/** The mapped replacement for a code point, or null if it is left unchanged. */
	public String mappingFor(int codePoint) {
		return map.get(codePoint);
	}

	public int size() {
		return map.size();
	}
}
