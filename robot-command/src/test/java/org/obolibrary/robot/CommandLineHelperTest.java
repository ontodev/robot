package org.obolibrary.robot;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.Options;
import org.apache.commons.io.IOUtils;
import org.junit.Test;
import org.semanticweb.owlapi.model.OWLOntology;

/** Tests for CommandLineHelper. */
public class CommandLineHelperTest {

  /**
   * Test command line splitting.
   *
   * @throws Exception on parsing problem
   */
  @Test
  public void testParseArgs() throws Exception {
    String arg = "";
    List<String> args = new ArrayList<String>();
    assertEquals("Empty arg list", CommandLineHelper.parseArgList(arg), args);

    arg = "command";
    args.clear();
    args.add("command");
    assertEquals("Just a command", CommandLineHelper.parseArgList(arg), args);

    arg = "command -i --foo PARAM 'single quoted' \"double quoted\"";
    args.clear();
    args.add("command");
    args.add("-i");
    args.add("--foo");
    args.add("PARAM");
    args.add("single quoted");
    args.add("double quoted");
    assertEquals("Basic command", CommandLineHelper.parseArgList(arg), args);

    arg = "command 'nested \"quotes\" with \\\" escapes and\nnewlines'";
    args.clear();
    args.add("command");
    args.add("nested \"quotes\" with \\\" escapes and\nnewlines");
    assertEquals("Nested quotations", CommandLineHelper.parseArgList(arg), args);

    // Expect an Exception here
    assertThrows(
        Exception.class,
        () -> {
          CommandLineHelper.parseArgList("unbalanced 'quotes");
        });
  }

  /**
   * Test handling an input ontology that requires a catalog file.
   *
   * @throws Exception on parsing problem
   */
  @Test
  public void testGetInputOntology() throws Exception {
    String[] args = {"--input", "../robot-core/src/test/resources/catalog_test.owl"};
    Options o = CommandLineHelper.getCommonOptions();
    o.addOption("i", "input", true, "load ontology from a file");
    o.addOption("I", "input-iri", true, "load ontology from an IRI");
    CommandLine line = CommandLineHelper.getCommandLine("usage", o, args);
    IOHelper ioHelper = CommandLineHelper.getIOHelper(line);
    CommandLineHelper.getInputOntology(ioHelper, line);
    assert true;
  }

  /**
   * Test that a .gz output without --format is written to the .gz path. See issue #1307.
   *
   * @throws Exception on any problem
   */
  @Test
  public void testSaveCompressedOutputWithoutFormat() throws Exception {
    File dir = Files.createTempDirectory("robot-gz").toFile();
    File gz = new File(dir, "out.ttl.gz");
    File plain = new File(dir, "out.ttl");
    String[] args = {"--output", gz.getPath()};
    Options o = CommandLineHelper.getCommonOptions();
    o.addOption("o", "output", true, "save ontology to a file");
    o.addOption("f", "format", true, "the format: RDFXML, OBO, etc.");
    CommandLine line = CommandLineHelper.getCommandLine("usage", o, args);
    IOHelper ioHelper = CommandLineHelper.getIOHelper(line);
    OWLOntology ontology = ioHelper.loadOntology("../robot-core/src/test/resources/simple.owl");
    CommandLineHelper.maybeSaveOutput(line, ontology);
    assertTrue("Expected compressed output at " + gz, gz.exists());
    assertTrue("Did not expect uncompressed output at " + plain, !plain.exists());
    try (InputStream is = new GZIPInputStream(new FileInputStream(gz))) {
      String content = new String(IOUtils.toByteArray(is), StandardCharsets.UTF_8);
      assertTrue("Expected Turtle content", content.contains("@prefix"));
    }
  }
}
