package tools.vitruv.cli.configuration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.vitruv.cli.configuration.ReactionsFile.Declaration;

class ReactionsFileTest {

  @Test
  void findsTheDeclarations() {
    ReactionsFile file =
        ReactionsFile.parse(
            """
            import java.util.List
            import static extension foo.Bar.*
            import "http://a" as a
            import 'http://b' as b using qualified names

            reactions: aToB
            in reaction to changes in a
            execute actions in b
            import routines shared
            import other using qualified names

            reaction X {
              after element a::A created
              call create(newValue)
            }

            reactions : bToA in reaction to changes in b
            execute actions in a
            """);

    assertThat(file.metamodelImports())
        .containsExactly(new Declaration("http://a", 3), new Declaration("http://b", 4));
    assertThat(file.segments())
        .containsExactly(new Declaration("aToB", 6), new Declaration("bToA", 17));
    assertThat(file.segmentImports())
        .containsExactly(new Declaration("shared", 9), new Declaration("other", 10));
  }

  @Test
  void ignoresCommentsAndStrings() {
    ReactionsFile file =
        ReactionsFile.parse(
            """
            // import "http://comment" as c
            /* reactions: old in reaction to changes in a
               import "http://old" as o */
            import "http://a//b" as a // reactions: end in reaction to
            reactions: current in reaction to changes in a execute actions in a
            routine r() {
              update {
                println("import \\"x\\" // text")
                println('''import more /* text''')
                println('import text')
              }
            }
            import real
            """);

    assertThat(file.metamodelImports()).containsExactly(new Declaration("http://a//b", 4));
    assertThat(file.segments()).containsExactly(new Declaration("current", 5));
    assertThat(file.segmentImports()).containsExactly(new Declaration("real", 13));
  }

  @Test
  void unfinishedFilesHaveTheDeclarationsUpToThere() {
    assertThat(ReactionsFile.parse("").segments()).isEmpty();
    assertThat(ReactionsFile.parse("import \"http://a\" as a /*").metamodelImports()).hasSize(1);
    assertThat(ReactionsFile.parse("import \"http://a").metamodelImports()).isEmpty();
    assertThat(ReactionsFile.parse("reactions: \"").segments()).isEmpty();
  }
}
