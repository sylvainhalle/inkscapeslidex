package ca.leduotang.inkscapeslide;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class PublishOutputTest
{
	@TempDir
	Path dir;

	private static final byte[] DATA = {1, 2, 3};

	@Test
	public void checksAllInputsInBothOrders() throws IOException
	{
		Path first = Files.writeString(dir.resolve("first.svg"), "A");
		Path last = Files.writeString(dir.resolve("last.svg"), "B");
		List<String> batch = List.of(first.toString(), "-", last.toString());
		assertTrue(Main.isInput(batch, last));
		assertTrue(Main.isInput(batch, first));
		assertFalse(Main.isInput(batch, Files.writeString(dir.resolve("other.pdf"), "other")));
		assertFalse(Main.isInput(batch, dir.resolve("new.pdf")));
	}

	@Test
	public void replacesEachOutputSeparately() throws IOException
	{
		Path file = dir.resolve("layer.pdf");
		Main.publish(file, out -> out.write(DATA));
		assertArrayEquals(DATA, Files.readAllBytes(file));
		Main.publish(file, out -> out.write(42));
		assertArrayEquals(new byte[] {42}, Files.readAllBytes(file));
		assertThrows(IOException.class, () -> Main.publish(dir, out -> out.write(DATA)));
	}

	@Test
	public void hardLinkRetainsPreviousContent() throws IOException
	{
		Path old = Files.writeString(dir.resolve("old.pdf"), "previous");
		Path target = dir.resolve("slides.pdf");
		try
		{
			Files.createLink(target, old);
		}
		catch (UnsupportedOperationException | IOException e)
		{
			Assumptions.abort("Hard links unavailable: " + e.getMessage());
		}
		assertTrue(Main.isInput(List.of("-", old.toString()), target));
		Main.publish(target, out -> out.write(DATA));
		assertEquals("previous", Files.readString(old));
		assertArrayEquals(DATA, Files.readAllBytes(target));
		assertFalse(Files.isSameFile(old, target));
	}

	@Test
	public void rejectedPartialWriteProtectsTargetAndRemovesTemporaryFile() throws IOException
	{
		Path target = dir.resolve("slides.pdf");
		Main.OutputWriter failing = out -> {
			out.write(42);
			throw new IOException("Interrupted output");
		};
		for (boolean exists : new boolean[] {false, true})
		{
			if (exists)
			{
				Files.writeString(target, "previous");
			}
			IOException error = assertThrows(IOException.class, () -> Main.publish(target, failing));
			assertEquals("Interrupted output", error.getMessage());
			if (exists)
			{
				assertEquals("previous", Files.readString(target));
			}
			try (Stream<Path> files = Files.list(dir))
			{
				assertEquals(exists ? 1 : 0, files.count());
			}
		}
	}

	@Test
	public void symbolicLinkIsNotReplacedOrFollowed() throws IOException
	{
		Path original = Files.writeString(dir.resolve("original.pdf"), "previous");
		Path link = dir.resolve("slides.pdf");
		try
		{
			Files.createSymbolicLink(link, original);
		}
		catch (UnsupportedOperationException | IOException e)
		{
			Assumptions.abort("Symbolic links unavailable: " + e.getMessage());
		}
		assertThrows(IOException.class, () -> Main.publish(link, out -> out.write(DATA)));
		assertTrue(Files.isSymbolicLink(link));
		assertEquals("previous", Files.readString(original));
	}

	@Test
	public void replacementPreservesMode() throws IOException
	{
		Assumptions.assumeTrue(Files.getFileStore(dir).supportsFileAttributeView("posix"));
		Path file = Files.writeString(dir.resolve("slides.pdf"), "previous");
		Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r-----"));
		Main.publish(file, out -> out.write(DATA));
		assertEquals("rw-r-----", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
		Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("r--r-----"));
		assertThrows(IOException.class, () -> Main.publish(file, out -> out.write(42)));
		assertArrayEquals(DATA, Files.readAllBytes(file));
	}
}
