/*
    Create slideshows from Inkscape SVG files
    Copyright (C) 2023-2026 Sylvain Hallé

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package ca.leduotang.inkscapeslide;

import java.io.IOException;
import java.nio.file.Path;

public class NamedInkscapeRunnable extends InkscapeRunnable
{
	protected final String m_filename;

	public NamedInkscapeRunnable(String ink_path, String export_type, String filename, String file_contents, StatusCallback callback, boolean only_one_page)
	{
		super(ink_path, file_contents, callback, only_one_page, export_type);
		m_filename = filename;
	}

	@Override
	public void run()
	{
		m_outputBytes = null;
		String[] arguments;
		if (m_outFormat.compareToIgnoreCase("PDF") == 0)
		{
			arguments = new String[] {m_inkPath, "--pipe", "--export-filename=-", "--export-type=" + m_outFormat};
		}
		else if (m_outFormat.compareToIgnoreCase("PNG") == 0)
		{
			// Assume PNG exported at 600 dpi
			arguments = new String[] {m_inkPath, "--pipe", "--export-filename=-", "--export-type=" + m_outFormat, "--export-dpi=600"};
		}
		else
		{
			m_callback.error("Unsupported export type: " + m_outFormat);
			m_callback.done();
			return;
		}
		CommandRunner runner = new CommandRunner(arguments, m_fileContents);
		try
		{
			runner.run();
			if (runner.getErrorCode() != 0)
			{
				m_callback.error("Inkscape failed for " + m_filename + " with code " + runner.getErrorCode());
				return;
			}
			byte[] bytes = runner.getBytes();
			if (bytes == null || bytes.length == 0)
			{
				m_callback.error("No output for " + m_filename);
				return;
			}
			Main.publish(Path.of(m_filename), out -> out.write(bytes));
			m_outputBytes = bytes;
		}
		catch (IOException e)
		{
			m_callback.error("Cannot write " + m_filename + ": " + e.getMessage());
		}
		finally
		{
			m_callback.done();
		}
	}
}
