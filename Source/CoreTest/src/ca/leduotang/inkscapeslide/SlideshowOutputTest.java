package ca.leduotang.inkscapeslide;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class SlideshowOutputTest
{
	@TempDir
	Path directory;

	@Test
	public void replaceOnlyTheLastExtension()
	{
		assertEquals("svg/deck.svg.backup.pdf", Main.outputFilename("svg/deck.svg.backup.SvG", "pdf"));
		assertEquals("slides.png", Main.outputFilename("slides.sVgZ", "png"));
		assertEquals("slides.pdf", Main.outputFilename("slides", "pdf"));
	}

	@Test
	public void emptyDeckKeepsSourceAndPreviousOutput() throws Exception
	{
		checkFailure("slides.SVG", "@template:", false);
	}

	@Test
	public void compressedSyntaxErrorKeepsSourceAndPreviousOutput() throws Exception
	{
		checkFailure("slides.SvGz", "@template: Logo,", true);
	}

	private void checkFailure(String name, String line, boolean compressed) throws Exception
	{
		String svg = "<svg xmlns='http://www.w3.org/2000/svg' "
				+ "xmlns:inkscape='http://www.inkscape.org/namespaces/inkscape'>"
				+ "<g inkscape:groupmode='layer' inkscape:label='content'>"
				+ "<text><tspan>" + line + "</tspan></text></g></svg>";
		Path input = directory.resolve(name);
		if (compressed)
		{
			try (GZIPOutputStream out = new GZIPOutputStream(Files.newOutputStream(input)))
			{
				out.write(svg.getBytes(StandardCharsets.UTF_8));
			}
		}
		else
		{
			Files.writeString(input, svg);
		}
		byte[] original = Files.readAllBytes(input);
		Path pdf = Files.writeString(directory.resolve("slides.pdf"), "previous output");
		assertEquals(Main.RET_SYNTAX, Main.doMain(new String[]{input.toString()}));
		assertArrayEquals(original, Files.readAllBytes(input));
		assertEquals("previous output", Files.readString(pdf));
	}
}
