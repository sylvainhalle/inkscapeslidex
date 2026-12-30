package ca.leduotang.inkscapeslide;

import static org.junit.jupiter.api.Assertions.*;

import java.io.StringReader;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

public class TemplateLayersTest
{
	private List<Document> slides(String... lines) throws Exception
	{
		String xml = "<svg xmlns='http://www.w3.org/2000/svg' "
				+ "xmlns:inkscape='http://www.inkscape.org/namespaces/inkscape' "
				+ "xmlns:sodipodi='http://sodipodi.sourceforge.net/DTD/sodipodi-0.dtd'>"
				+ "<defs/><sodipodi:namedview/>"
				+ "<g id='bg' inkscape:groupmode='layer' inkscape:label='BG'/>"
				+ "<g id='fg' inkscape:groupmode='layer' inkscape:label='FG'/>"
				+ "<g inkscape:groupmode='layer' inkscape:label='content'><text><tspan>"
				+ String.join("</tspan><tspan>", lines) + "</tspan></text></g></svg>";
		Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
				.parse(new InputSource(new StringReader(xml)));
		CommandInterpreter interpreter = new CommandInterpreter(doc);
		interpreter.interpret();
		return interpreter.getSlides();
	}

	private Element firstLayer(Document slide, int count)
	{
		assertEquals(count, slide.getElementsByTagName("g").getLength());
		return (Element) slide.getElementsByTagName("g").item(0);
	}

	@Test
	public void styledInstructionClearsTheTemplate() throws Exception
	{
		List<Document> pages = slides("@template: BG", "FG",
				"<tspan style='fill:red'>@template:</tspan>", "FG");
		assertEquals(2, pages.size());
		assertEquals("bg", firstLayer(pages.get(0), 2).getAttribute("id"));
		assertEquals("fg", firstLayer(pages.get(1), 1).getAttribute("id"));
	}

	@Test
	public void repeatedTemplateLayerIsDrawnOnce() throws Exception
	{
		Document page = slides("@template: BG,BG", "FG").get(0);
		assertEquals("bg", firstLayer(page, 2).getAttribute("id"));
	}

	@Test
	public void slideOpacityOverridesTheTemplateForOneSlide() throws Exception
	{
		List<Document> pages = slides("@template: BG*0.5", "FG,BG*0.25", "FG");
		assertEquals("0.25", firstLayer(pages.get(0), 2).getAttribute("opacity"));
		assertEquals("0.5", firstLayer(pages.get(1), 2).getAttribute("opacity"));
	}

	@Test
	public void clearingTheTemplateKeepsExplicitLayers() throws Exception
	{
		List<Document> pages = slides("@template: BG", "BG", "@template:", "+FG");
		assertEquals("bg", firstLayer(pages.get(0), 1).getAttribute("id"));
		assertEquals("bg", firstLayer(pages.get(1), 2).getAttribute("id"));
	}
}
