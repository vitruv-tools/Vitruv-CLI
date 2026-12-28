package tools.vitruv.cli.check;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.eclipse.emf.ecore.EcorePackage;
import tools.vitruv.cli.configuration.ReactionsFile;
import tools.vitruv.cli.configuration.ReactionsFile.Declaration;

/** Checks whether the reactions files of a configuration fit to each other and the metamodels. */
final class ReactionsCheck {
  private final List<Finding> findings = new ArrayList<>();
  private final MetamodelCheck metamodels;

  /**
   * Checks the reactions files.
   *
   * @param files the reactions files of the configuration
   * @param metamodels the checked metamodels of the configuration
   */
  ReactionsCheck(List<Path> files, MetamodelCheck metamodels) {
    this.metamodels = metamodels;
    checkFileNames(files);
    Map<Path, ReactionsFile> contents = new LinkedHashMap<>();
    for (Path file : files) {
      ReactionsFile content = read(file);
      if (content != null) {
        contents.put(file, content);
      }
    }
    Map<String, Path> segments = new HashMap<>();
    contents.forEach((file, content) -> checkSegments(file, content, segments));
    contents.forEach(this::checkMetamodelImports);
    if (contents.size() == files.size()) {
      contents.forEach((file, content) -> checkSegmentImports(file, content, segments));
    }
  }

  /**
   * Returns the problems of the reactions files.
   *
   * @return the findings
   */
  List<Finding> findings() {
    return List.copyOf(findings);
  }

  private void checkFileNames(List<Path> files) {
    Map<String, Path> fileNames = new HashMap<>();
    for (Path file : files) {
      Path other =
          fileNames.putIfAbsent(file.getFileName().toString().toLowerCase(Locale.ROOT), file);
      if (other != null) {
        findings.add(
            Finding.error(
                file,
                other.equals(file)
                    ? "The reactions file is given more than once"
                    : "Has the same file name as "
                        + Finding.display(other)
                        + ", but the project contains all reactions files in one folder"));
      }
    }
  }

  private ReactionsFile read(Path file) {
    if (!Files.isRegularFile(file)) {
      findings.add(Finding.error(file, "The file does not exist"));
      return null;
    }
    try {
      return ReactionsFile.read(file);
    } catch (IOException e) {
      findings.add(Finding.error(file, "The file cannot be read: " + e.getMessage()));
      return null;
    }
  }

  private void checkSegments(Path file, ReactionsFile content, Map<String, Path> segments) {
    if (content.segments().isEmpty()) {
      findings.add(
          Finding.error(
              file,
              "Declares no reactions (expected 'reactions: <name> in reaction to changes in"
                  + " <metamodel> execute actions in <metamodel>')"));
    }
    for (Declaration segment : content.segments()) {
      Path other = segments.putIfAbsent(segment.name(), file);
      if (other != null) {
        findings.add(
            Finding.error(
                file,
                segment.line(),
                "The name '"
                    + segment.name()
                    + "' is already used by the reactions in "
                    + Finding.display(other)));
      }
    }
  }

  private void checkMetamodelImports(Path file, ReactionsFile content) {
    if (!metamodels.allMetamodelsRead()) {
      return;
    }
    for (Declaration metamodelImport : content.metamodelImports()) {
      String uri = metamodelImport.name();
      if (!metamodels.namespaceUris().contains(uri) && !EcorePackage.eNS_URI.equals(uri)) {
        findings.add(
            Finding.error(
                file,
                metamodelImport.line(),
                "Imports '" + uri + "', but no configured metamodel has this namespace URI"));
      }
    }
  }

  private void checkSegmentImports(
      Path file, ReactionsFile content, Map<String, Path> segments) {
    for (Declaration segmentImport : content.segmentImports()) {
      if (!segments.containsKey(segmentImport.name())) {
        findings.add(
            Finding.error(
                file,
                segmentImport.line(),
                "Imports the reactions '"
                    + segmentImport.name()
                    + "', which no configured reactions file declares"));
      }
    }
  }
}
