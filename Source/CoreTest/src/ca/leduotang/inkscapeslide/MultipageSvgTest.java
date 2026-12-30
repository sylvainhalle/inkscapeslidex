package ca.leduotang.inkscapeslide;

import static org.junit.jupiter.api.Assertions.*;

import java.io.StringReader;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

public class MultipageSvgTest
{
	private Document slide(String box, String extra) throws Exception
	{
		String xml = "<svg xmlns='http://www.w3.org/2000/svg' viewBox='" + box + "' "
				+ "xmlns:inkscape='http://www.inkscape.org/namespaces/inkscape' "
				+ "xmlns:sodipodi='http://sodipodi.sourceforge.net/DTD/sodipodi-0.dtd' "
				+ "xmlns:xlink='http://www.w3.org/1999/xlink'>"
				+ "<sodipodi:namedview/>"
				+ "<defs><linearGradient id='paint'/></defs>"
				+ "<g id='layer'><rect id='tile' style='fill:url(#paint)'/>"
				+ "<use xlink:href='#tile'/><image href='image.png'/>" + extra + "</g></svg>";
		return DocumentBuilderFactory.newInstance().newDocumentBuilder()
				.parse(new InputSource(new StringReader(xml)));
	}

	private Element element(Document doc, String tag, int index)
	{
		return (Element) doc.getElementsByTagName(tag).item(index);
	}

	@Test
	public void pagesFollowSlideOrderAndClipOverflow() throws Exception
	{
		Document a = slide("0 0 120.5 80", "<text>first</text>");
		Document b = slide("0 0 120.5 80", "<text>second</text>");
		Document deck = MultipageSvg.combine(List.of(a, b));
		assertEquals(2, deck.getElementsByTagName("inkscape:page").getLength());
		assertEquals("120.5", element(deck, "inkscape:page", 1).getAttribute("x"));
		assertEquals("80", element(deck, "inkscape:page", 1).getAttribute("height"));
		assertEquals("first", element(deck, "text", 0).getTextContent());
		assertEquals("second", element(deck, "text", 1).getTextContent());
		Element page = (Element) element(deck, "text", 1).getParentNode().getParentNode();
		assertEquals("translate(120.5,0)", page.getAttribute("transform"));
		assertEquals("url(#slide-clip)", page.getAttribute("clip-path"));
		assertEquals("120.5", element(deck, "rect", 0).getAttribute("width"));
	}

	@Test
	public void idsAndReferencesStayOnTheCorrectPage() throws Exception
	{
		Document slide = slide("0,0,50,30", "");
		Document deck = MultipageSvg.combine(List.of(slide, slide));
		for (int i = 0; i < 2; i++)
		{
			Element gradient = element(deck, "linearGradient", i);
			Element tile = element(deck, "rect", i + 1);
			assertEquals("fill:url(#" + gradient.getAttribute("id") + ")", tile.getAttribute("style"));
			assertEquals("#" + tile.getAttribute("id"), element(deck, "use", i).getAttribute("xlink:href"));
			assertEquals("image.png", element(deck, "image", i).getAttribute("href"));
		}
		assertNotEquals(element(deck, "rect", 1).getAttribute("id"), element(deck, "rect", 2).getAttribute("id"));
		assertEquals("tile", element(slide, "rect", 0).getAttribute("id"));
		assertEquals("#tile", element(slide, "use", 0).getAttribute("xlink:href"));
	}

	@Test
	public void unsupportedInputsKeepTheOldPath() throws Exception
	{
		Document ok = slide("0 0 50 30", "");
		assertNull(MultipageSvg.combine(List.of()));
		assertNull(MultipageSvg.combine(List.of(ok)));
		for (String box : List.of("", "0 0 0 30", "0 0 bad 30", "5 0 50 30", "0 0 NaN 30"))
		{
			assertNull(MultipageSvg.combine(List.of(slide(box, ""), ok)));
		}
		assertNull(MultipageSvg.combine(List.of(ok, slide("0 0 50 30", "<style>#tile {fill:red}</style>"))));
	}

	@Test
	public void unsafeRootReferencesAndMissingNamespacesKeepTheOldPath() throws Exception
	{
		for (String attr : List.of("xmlns", "xmlns:inkscape", "xmlns:sodipodi"))
		{
			Document doc = slide("0 0 50 30", "");
			doc.getDocumentElement().removeAttribute(attr);
			assertNull(MultipageSvg.combine(List.of(doc, doc)));
		}
		for (String attr : List.of("style", "fill", "filter"))
		{
			Document doc = slide("0 0 50 30", "");
			doc.getDocumentElement().setAttribute(attr, "url( '#paint' )");
			assertNull(MultipageSvg.combine(List.of(doc, doc)));
		}
	}

	@Test
	public void mismatchedViewportDoesNotStretchSlides() throws Exception
	{
		Document doc = slide("0 0 100 100", "");
		Element root = doc.getDocumentElement();
		root.setAttribute("width", "200");
		root.setAttribute("height", "100");
		assertNull(MultipageSvg.combine(List.of(doc, doc)));
		root.setAttribute("preserveAspectRatio", "none");
		assertNotNull(MultipageSvg.combine(List.of(doc, doc)));
	}

	@Test
	public void compareOnlyKnownViewportLengthsInTheSameUnits() throws Exception
	{
		Document doc = slide("0 0 100 50", "");
		Element root = doc.getDocumentElement();
		root.setAttribute("width", "20mm");
		assertNull(MultipageSvg.combine(List.of(doc, doc)));
		for (String height : List.of("20mm", "10cm", "10%", "0mm"))
		{
			root.setAttribute("height", height);
			assertNull(MultipageSvg.combine(List.of(doc, doc)));
		}
		root.setAttribute("height", "10mm");
		assertNotNull(MultipageSvg.combine(List.of(doc, doc)));
	}

	@Test
	public void existingPagesAreNotReplaced() throws Exception
	{
		for (String name : List.of("inkscape:page", "alternate:page"))
		{
			Document doc = slide("0 0 50 30", "");
			element(doc, "sodipodi:namedview", 0).appendChild(doc.createElement(name));
			assertNull(MultipageSvg.combine(List.of(doc, doc)));
		}
	}
}
