package org.obolibrary.robot;

import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Verifies that chained OBO conversion retains configured prefixes. */
public class ChainedPrefixTest {

  @Rule public TemporaryFolder folder = new TemporaryFolder();

  /**
   * Convert an ontology with directly configured prefixes from inline and JSON-LD options.
   *
   * @throws Exception on command or fixture errors
   */
  @Test
  public void testConvertConfiguredPrefixesAfterAnnotate() throws Exception {
    File input = folder.newFile("input.ofn");
    Files.writeString(
        input.toPath(),
        "Ontology(<http://purl.obolibrary.org/obo/chebi.owl>\n"
            + "Declaration(Class(<http://purl.obolibrary.org/obo/CHEBI_15377>))\n"
            + "Declaration(AnnotationProperty(<https://example.org/foo/annotation>))\n"
            + "AnnotationAssertion(<https://example.org/foo/annotation> "
            + "<http://purl.obolibrary.org/obo/CHEBI_15377> \"Example\")\n"
            + ")\n");
    File prefixes = folder.newFile("prefixes.json");
    Files.writeString(
        prefixes.toPath(), "{\"@context\":{\"custom\":\"https://example.org/foo/\"}}");

    for (String[] options :
        new String[][] {
          {"--prefix", "custom: https://example.org/foo/"},
          {"--prefixes", prefixes.toString()}
        }) {
      CommandState state =
          new AnnotateCommand()
              .execute(
                  new CommandState(),
                  new String[] {
                    "--input", input.toString(), "--annotation", "rdfs:comment", "Fixture"
                  });
      assertConversion(state, options);
    }
  }

  /**
   * Convert an ontology after each mode of merging the template into its input.
   *
   * @throws Exception on command or fixture errors
   */
  @Test
  public void testTemplateConfiguredPrefixesAfterMerge() throws Exception {
    File input = folder.newFile("base.ofn");
    Files.writeString(input.toPath(), "Ontology(<http://purl.obolibrary.org/obo/chebi.owl>)");
    File template = folder.newFile("input.tsv");
    Files.writeString(
        template.toPath(),
        "ID\tLabel\tType\tValue\nID\tLABEL\tTYPE\tA custom:annotation\n"
            + "custom:annotation\tannotation\towl:AnnotationProperty\t\n"
            + "CHEBI:15377\tClass A\towl:Class\tExample\n");

    for (String merge : new String[] {"--merge-before", "--merge-after"}) {
      CommandState state =
          new TemplateCommand()
              .execute(
                  null,
                  new String[] {
                    "--input",
                    input.toString(),
                    "--template",
                    template.toString(),
                    "--prefix",
                    "custom: https://example.org/foo/",
                    merge
                  });
      assertConversion(state, new String[0]);
    }
  }

  private void assertConversion(CommandState state, String[] options) throws Exception {
    File output = folder.newFile();
    List<String> args =
        new ArrayList<>(Arrays.asList("--format", "obo", "--output", output.toString()));
    args.addAll(Arrays.asList(options));
    new ConvertCommand().execute(state, args.toArray(new String[0]));
    String value = Files.readString(output.toPath());
    assertTrue(value, value.contains("idspace: custom https://example.org/foo/"));
    assertTrue(value, value.contains("property_value: custom:annotation \"Example\""));
  }
}
