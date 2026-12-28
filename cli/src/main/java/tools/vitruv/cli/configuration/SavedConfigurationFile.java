package tools.vitruv.cli.configuration;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Reads and writes {@link SavedConfiguration}s as JSON files. The file contains the paths relative
 * to its own directory, such that it can be moved or shared together with the metamodels and
 * reactions it refers to.
 */
public final class SavedConfigurationFile {
  /** Version of the file format that is written and read. */
  static final int VERSION = 1;

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private SavedConfigurationFile() {}

  /** The content of the file. Parts that are missing in the configuration are left out. */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  record Content(
      Integer version,
      String folder,
      String userInteractor,
      List<MetamodelContent> metamodels,
      List<String> reactions,
      String reactionsDirectory,
      List<String> constraints,
      String constraintsDirectory) {}

  /** The files of a metamodel. */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  record MetamodelContent(String ecore, String genmodel) {}

  /**
   * Writes the configuration to the file. An existing file is only replaced if it contains a saved
   * configuration, such that a mistyped argument does not overwrite a metamodel.
   *
   * @param file the file to write
   * @param configuration the configuration to save
   * @throws IOException if the file cannot be written
   * @throws IllegalArgumentException if the file exists but is no saved configuration
   */
  public static void write(Path file, SavedConfiguration configuration) throws IOException {
    Path target = file.toAbsolutePath().normalize();
    if (Files.exists(target) && !isSavedConfiguration(target)) {
      throw new IllegalArgumentException(
          "Not overwriting " + target + ", because it is no saved configuration");
    }
    Path base = target.getParent();
    Content content =
        new Content(
            VERSION,
            relative(base, configuration.folder()),
            configuration.userInteractor(),
            configuration.metamodels().stream()
                .map(
                    metamodel ->
                        new MetamodelContent(
                            relative(base, metamodel.ecore()),
                            relative(base, metamodel.genmodel())))
                .toList(),
            configuration.reactions().stream().map(path -> relative(base, path)).toList(),
            relative(base, configuration.reactionsDirectory()),
            configuration.constraints().stream().map(path -> relative(base, path)).toList(),
            relative(base, configuration.constraintsDirectory()));

    DefaultIndenter indenter = new DefaultIndenter("  ", "\n");
    DefaultPrettyPrinter printer =
        new DefaultPrettyPrinter().withObjectIndenter(indenter).withArrayIndenter(indenter);
    String json = MAPPER.writer(printer).writeValueAsString(content);
    Files.createDirectories(base);
    Files.writeString(target, json + "\n");
  }

  /**
   * Reads a saved configuration.
   *
   * @param file the file to read
   * @return the configuration, with the paths resolved against the directory of the file
   * @throws IOException if the file cannot be read
   * @throws IllegalArgumentException if the file does not exist or is no saved configuration
   */
  public static SavedConfiguration read(Path file) throws IOException {
    Path source = file.toAbsolutePath().normalize();
    if (!Files.isRegularFile(source)) {
      throw new IllegalArgumentException("Saved configuration does not exist: " + source);
    }
    Content content;
    try {
      content = MAPPER.readValue(source.toFile(), Content.class);
    } catch (JsonProcessingException e) {
      String line = e.getLocation() == null ? "" : ", line " + e.getLocation().getLineNr();
      throw new IllegalArgumentException(
          "Not a saved configuration: " + source + line + ": " + e.getOriginalMessage(), e);
    }
    if (content == null || content.version() == null) {
      throw new IllegalArgumentException(
          "Not a saved configuration: " + source + ": the version is missing");
    }
    if (content.version() != VERSION) {
      throw new IllegalArgumentException(
          "Saved configuration "
              + source
              + " has version "
              + content.version()
              + ", but this version of the CLI reads version "
              + VERSION);
    }
    Path base = source.getParent();
    return new SavedConfiguration(
        resolve(base, content.folder()),
        content.userInteractor(),
        metamodels(source, content),
        paths(base, content.reactions()),
        resolve(base, content.reactionsDirectory()),
        paths(base, content.constraints()),
        resolve(base, content.constraintsDirectory()));
  }

  private static boolean isSavedConfiguration(Path file) throws IOException {
    try {
      Content content = MAPPER.readValue(file.toFile(), Content.class);
      return content != null && content.version() != null;
    } catch (JsonProcessingException e) {
      return false;
    }
  }

  private static List<SavedConfiguration.Metamodel> metamodels(Path source, Content content) {
    if (content.metamodels() == null) {
      return List.of();
    }
    return content.metamodels().stream()
        .map(
            metamodel -> {
              if (metamodel == null || metamodel.ecore() == null) {
                throw new IllegalArgumentException(
                    "Not a saved configuration: " + source + ": a metamodel has no 'ecore'");
              }
              return new SavedConfiguration.Metamodel(
                  resolve(source.getParent(), metamodel.ecore()),
                  resolve(source.getParent(), metamodel.genmodel()));
            })
        .toList();
  }

  private static List<Path> paths(Path base, List<String> values) {
    return values == null
        ? List.of()
        : values.stream().filter(Objects::nonNull).map(value -> resolve(base, value)).toList();
  }

  private static Path resolve(Path base, String value) {
    return value == null ? null : base.resolve(value).normalize();
  }

  /** Returns the path relative to the base, or the absolute path if it is on another drive. */
  private static String relative(Path base, Path path) {
    if (path == null) {
      return null;
    }
    boolean sameRoot = Objects.equals(base.getRoot(), path.getRoot());
    String value = (sameRoot ? base.relativize(path) : path).toString();
    return value.isEmpty() ? "." : value.replace(File.separatorChar, '/');
  }
}
