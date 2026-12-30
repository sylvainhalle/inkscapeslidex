package ca.leduotang.inkscapeslide;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.transform.TransformerException;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

/** Builds one Inkscape page per interpreted slide for a single PDF export. */
final class MultipageSvg
{
	private static final Pattern LOCAL_URL = Pattern.compile("url\\(\\s*['\"]?#", Pattern.CASE_INSENSITIVE);

	private static final Pattern LENGTH = Pattern.compile(
			"([+]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?)(px|mm|cm|in|pt|pc|)");

	private MultipageSvg()
	{
	}

	/** Return null to request the conventional per-slide export. */
	static byte[] export(List<Document> slides, String inkPath) throws TransformerException
	{
		Document deck = combine(slides);
		if (deck == null)
		{
			return null;
		}
		// Inkscape exports all PDF pages together by default. Explicitly
		// passing --export-page=all would create one file per page.
		ByteArrayOutputStream xml = new ByteArrayOutputStream();
		new SvgPrinter().print(deck, xml);
		Process process = null;
		try
		{
			process = new ProcessBuilder(inkPath, "--pipe", "--export-type=pdf", "--export-filename=-")
					.redirectError(ProcessBuilder.Redirect.INHERIT).start();
			try (OutputStream input = process.getOutputStream())
			{
				xml.writeTo(input);
			}
			byte[] pdf;
			try (InputStream output = process.getInputStream())
			{
				pdf = output.readAllBytes();
			}
			if (process.waitFor() != 0)
			{
				return null;
			}
			// An older Inkscape may silently ignore page definitions.
			try (PDDocument result = PDDocument.load(pdf))
			{
				return result.getNumberOfPages() == slides.size() ? pdf : null;
			}
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			throw new TransformerException(e);
		}
		catch (IOException e)
		{
			return null;
		}
		finally
		{
			if (process != null && process.isAlive())
			{
				process.destroyForcibly();
			}
		}
	}

	static Document combine(List<Document> slides)
	{
		if (slides.size() < 2)
		{
			return null;
		}
		Document first = slides.get(0);
		Element source = first.getDocumentElement();
		// The CLI creates a namespace-unaware DOM. Only emit qualified names
		// when the expected prefixes are actually bound at the root.
		if (!"http://www.w3.org/2000/svg".equals(source.getAttribute("xmlns"))
				|| !"http://www.inkscape.org/namespaces/inkscape".equals(source.getAttribute("xmlns:inkscape"))
				|| !"http://sodipodi.sourceforge.net/DTD/sodipodi-0.dtd".equals(source.getAttribute("xmlns:sodipodi")))
		{
			return null;
		}
		// The root is shared. Its references cannot be scoped to just one slide.
		NamedNodeMap attributes = source.getAttributes();
		for (int i = 0; i < attributes.getLength(); i++)
		{
			if (LOCAL_URL.matcher(attributes.item(i).getNodeValue()).find())
			{
				return null;
			}
		}
		Element view = (Element) first.getElementsByTagName("sodipodi:namedview").item(0);
		if (view == null)
		{
			return null;
		}
		for (Node n = view.getFirstChild(); n != null; n = n.getNextSibling())
		{
			if (n.getNodeName().endsWith(":page") || "page".equals(n.getNodeName()))
			{
				return null;
			}
		}
		String[] box = source.getAttribute("viewBox").trim().split("[,\\s]+");
		if (box.length != 4)
		{
			return null;
		}
		double width, height;
		try
		{
			if (Double.parseDouble(box[0]) != 0 || Double.parseDouble(box[1]) != 0)
			{
				return null;
			}
			width = Double.parseDouble(box[2]);
			height = Double.parseDouble(box[3]);
		}
		catch (NumberFormatException e)
		{
			return null;
		}
		if (!(width > 0 && height > 0 && Double.isFinite(width * slides.size()) && Double.isFinite(height)))
		{
			return null;
		}
		if (!matchesViewport(source, width, height))
		{
			return null;
		}
		Document deck = (Document) first.cloneNode(false);
		Element root = (Element) deck.importNode(source, false);
		root.removeAttribute("id");
		deck.appendChild(root);
		view = deck.createElement("sodipodi:namedview");
		root.appendChild(view);
		Element defs = deck.createElement("defs");
		root.appendChild(defs);
		// Clip overflow at each page boundary so off-canvas artwork cannot
		// appear on the neighbouring page.
		Element clip = deck.createElement("clipPath");
		clip.setAttribute("id", "slide-clip");
		defs.appendChild(clip);
		Element rect = deck.createElement("rect");
		rect.setAttribute("width", box[2]);
		rect.setAttribute("height", box[3]);
		clip.appendChild(rect);
		for (int i = 0; i < slides.size(); i++)
		{
			Document slide = slides.get(i);
			if (slide.getElementsByTagName("style").getLength() > 0
					|| slide.getElementsByTagName("svg:style").getLength() > 0)
			{
				return null;
			}
			String x = Double.toString(i * width);
			Element page = deck.createElement("inkscape:page");
			page.setAttribute("x", x);
			page.setAttribute("y", "0");
			page.setAttribute("width", box[2]);
			page.setAttribute("height", box[3]);
			view.appendChild(page);
			Element group = deck.createElement("g");
			group.setAttribute("transform", "translate(" + x + ",0)");
			group.setAttribute("clip-path", "url(#slide-clip)");
			root.appendChild(group);
			for (Node n = slide.getDocumentElement().getFirstChild(); n != null; n = n.getNextSibling())
			{
				boolean definitions = "defs".equals(n.getNodeName());
				if (definitions || "g".equals(n.getNodeName()))
				{
					Element copy = (Element) deck.importNode(n, true);
					prefixIds(copy, "slide" + i + "-");
					if (definitions)
					{
						while (copy.hasChildNodes())
						{
							defs.appendChild(copy.getFirstChild());
						}
					}
					else
					{
						group.appendChild(copy);
					}
				}
			}
		}
		return deck;
	}

	// Inkscape stretches each page to the viewport instead of preserving the
	// margins of a differently proportioned viewBox. Compare like units only.
	private static boolean matchesViewport(Element root, double width, double height)
	{
		if ((!root.hasAttribute("width") && !root.hasAttribute("height"))
				|| "none".equals(root.getAttribute("preserveAspectRatio").trim()))
		{
			return true;
		}
		Matcher w = LENGTH.matcher(root.getAttribute("width").trim());
		Matcher h = LENGTH.matcher(root.getAttribute("height").trim());
		if (!w.matches() || !h.matches() || !w.group(2).equals(h.group(2)))
		{
			return false;
		}
		double sx = Double.parseDouble(w.group(1)) / width;
		double sy = Double.parseDouble(h.group(1)) / height;
		return sx > 0 && sy > 0 && Math.abs(sx / sy - 1) < 1e-6;
	}

	/** Keep clones, gradients and other local references on their own page. */
	private static void prefixIds(Element element, String prefix)
	{
		NamedNodeMap attrs = element.getAttributes();
		for (int i = 0; i < attrs.getLength(); i++)
		{
			Node a = attrs.item(i);
			String key = a.getNodeName();
			String value = a.getNodeValue();
			if ("id".equals(key))
			{
				a.setNodeValue(prefix + value);
			}
			else if (("href".equals(key) || "xlink:href".equals(key)) && value.startsWith("#"))
			{
				a.setNodeValue("#" + prefix + value.substring(1));
			}
			else if (value.indexOf('#') != -1)
			{
				a.setNodeValue(LOCAL_URL.matcher(value).replaceAll("$0" + prefix));
			}
		}
		for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling())
		{
			if (child instanceof Element)
			{
				prefixIds((Element) child, prefix);
			}
		}
	}
}
