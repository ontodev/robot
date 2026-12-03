package org.obolibrary.robot;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Tests for options implemented by the template command. */
public class TemplateCommandTest {

  @Rule public TemporaryFolder folder = new TemporaryFolder();

  @Test
  public void testStrictConflictsInCsv() throws Exception {
    File input = folder.newFile("data.csv");
    String data = "Comment,ID,Label\n,ID,LABEL\n,CHEBI:15377,Water\n";
    for (String marker :
        new String[] {"<<<<<<< HEAD", "||||||| base", "=======", ">>>>>>> other"}) {
      Files.writeString(input.toPath(), data + marker + "\n");
      IllegalArgumentException error =
          assertThrows(
              IllegalArgumentException.class,
              () ->
                  new TemplateCommand()
                      .execute(null, new String[] {"--strict", "--template", input.toString()}));
      assertTrue(error.getMessage().contains("row 4 of " + input));
    }

    Files.writeString(input.toPath(), data + "ordinary comment\n,CHEBI:15378,Label with =======\n");
    assertNotNull(
        new TemplateCommand()
            .execute(null, new String[] {"--strict", "--template", input.toString()})
            .getOntology());
  }

  @Test
  public void testStrictConflictInExternalTsv() throws Exception {
    File input = folder.newFile("data.tsv");
    Files.writeString(input.toPath(), "ID\tLabel\nCHEBI:15377\tWater\n");
    File headers = folder.newFile("external.tsv");
    Files.writeString(headers.toPath(), "ID\tLabel\nID\tLABEL\n>>>>>>> other\n");
    IllegalArgumentException error =
        assertThrows(
            IllegalArgumentException.class,
            () ->
                new TemplateCommand()
                    .execute(
                        null,
                        new String[] {
                          "--strict",
                          "--template",
                          input.toString(),
                          "--external-template",
                          headers.toString()
                        }));
    assertTrue(error.getMessage().contains("row 3 of " + headers));
  }
}
