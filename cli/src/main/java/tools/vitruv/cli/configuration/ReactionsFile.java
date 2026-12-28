package tools.vitruv.cli.configuration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The declarations of a reactions file that connect it with the rest of the configuration. The file
 * is not parsed completely: whether its reactions are valid is only known after a build.
 *
 * @param metamodelImports the imported namespace URIs
 * @param segments the names of the declared reactions segments
 * @param segmentImports the names of the imported reactions segments
 */
public record ReactionsFile(
    List<Declaration> metamodelImports,
    List<Declaration> segments,
    List<Declaration> segmentImports) {

  private static final String NAME = "\\^?([A-Za-z_$][\\w$]*)";
  private static final Pattern METAMODEL_IMPORT =
      Pattern.compile("\\bimport\\s+([\"'])(.*?)\\1\\s+as\\b");
  private static final Pattern SEGMENT =
      Pattern.compile("\\breactions\\s*:\\s*" + NAME);
  private static final Pattern SEGMENT_IMPORT =
      Pattern.compile("\\bimport\\s+(?:routines\\s+)?" + NAME + "(?![\\w$.])");

  /**
   * A declaration in the file.
   *
   * @param name the declared or imported name
   * @param line the line of the declaration, starting with 1
   */
  public record Declaration(String name, int line) {}

  /**
   * Finds the declarations in a reactions file.
   *
   * @param file the reactions file
   * @return the declarations
   * @throws IOException if the file cannot be read
   */
  public static ReactionsFile read(Path file) throws IOException {
    return parse(Files.readString(file));
  }

  /**
   * Finds the declarations in the text of a reactions file.
   *
   * @param text the text
   * @return the declarations
   */
  static ReactionsFile parse(String text) {
    String code = blank(text, false);
    String codeWithoutStrings = blank(text, true);
    List<Declaration> segments = find(SEGMENT, 1, codeWithoutStrings, 0);
    // imports of Java types precede the first segment, imports of other segments follow it
    Matcher firstSegment = SEGMENT.matcher(codeWithoutStrings);
    int start = firstSegment.find() ? firstSegment.end() : codeWithoutStrings.length();
    return new ReactionsFile(
        find(METAMODEL_IMPORT, 2, code, 0),
        segments,
        find(SEGMENT_IMPORT, 1, codeWithoutStrings, start));
  }

  private static List<Declaration> find(Pattern pattern, int group, String text, int start) {
    List<Declaration> declarations = new ArrayList<>();
    Matcher matcher = pattern.matcher(text);
    int position = start;
    while (matcher.find(position)) {
      long lineBreaks = text.substring(0, matcher.start()).chars().filter(c -> c == '\n').count();
      declarations.add(new Declaration(matcher.group(group), (int) lineBreaks + 1));
      position = matcher.end();
    }
    return declarations;
  }

  /** Replaces comments, and optionally the content of strings, by spaces and keeps the lines. */
  private static String blank(String text, boolean strings) {
    StringBuilder result = new StringBuilder(text);
    int position = 0;
    while (position < text.length()) {
      char current = text.charAt(position);
      int end;
      boolean replace = true;
      if (text.startsWith("//", position)) {
        end = endOf(text, "\n", position + 2, 0);
      } else if (text.startsWith("/*", position)) {
        end = endOf(text, "*/", position + 2, 2);
      } else if (text.startsWith("'''", position)) {
        end = endOf(text, "'''", position + 3, 3);
        replace = strings;
      } else if (current == '"' || current == '\'') {
        end = endOfString(text, position);
        replace = strings;
      } else {
        position++;
        continue;
      }
      for (int i = position; replace && i < end; i++) {
        if (text.charAt(i) != '\n' && text.charAt(i) != '\r') {
          result.setCharAt(i, ' ');
        }
      }
      position = end;
    }
    return result.toString();
  }

  private static int endOf(String text, String delimiter, int start, int length) {
    int index = text.indexOf(delimiter, start);
    return index < 0 ? text.length() : index + length;
  }

  private static int endOfString(String text, int start) {
    for (int i = start + 1; i < text.length(); i++) {
      if (text.charAt(i) == '\\') {
        i++;
      } else if (text.charAt(i) == text.charAt(start)) {
        return i + 1;
      }
    }
    return text.length();
  }
}
