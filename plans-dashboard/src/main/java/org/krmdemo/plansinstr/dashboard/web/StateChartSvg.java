package org.krmdemo.plansinstr.dashboard.web;

import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The AuditStatus state chart of {@code plans-core}, with a live count on every status.
 *
 * <p>It renders the very template {@code plans-core} draws its javadoc diagram from
 * ({@code src/main/statechart/audit-status-horizontal.svg}, packaged in the {@code plans-core}
 * jar), so there is one drawing only. Every status in it is marked {@code data-status="X"}; this
 * class finds each one's box and adds a count badge {@code <g data-count="X">} at its corner, which
 * the page's {@code summary} events fill. Statuses link to their javadoc.
 *
 * <p>Rendered once; {@link #svg()} is the inline SVG markup for the page.
 */
public final class StateChartSvg {

    /** The template in the {@code plans-core} jar. */
    public static final String TEMPLATE = "org/krmdemo/plansinstr/core/statechart/audit-status-horizontal.svg";
    /** The javadoc of AuditStatus on the project's pages. */
    public static final String JAVADOC = "https://krm-demo.github.io/ai-plans-instr/main/plans-core/apidocs/"
            + "org/krmdemo/plansinstr/core/model/enums/AuditStatus.html";

    private static final Pattern TRANSLATE = Pattern.compile("translate\\(\\s*([-\\d.]+)[\\s,]+([-\\d.]+)\\s*\\)");

    /** Where a status is drawn. */
    record Box(double x, double y, double width, double height) {
    }

    private final String svg;
    private final Map<String, Box> boxes;

    public StateChartSvg() {
        this(render());
    }

    StateChartSvg(String rendered) {
        Document doc = parse(rendered);
        Element root = doc.getDocumentElement();
        root.removeAttribute("width");
        root.removeAttribute("height");
        root.removeAttribute("xmlns:th");
        root.setAttribute("class", "state-chart");
        root.setAttribute("role", "img");

        this.boxes = new LinkedHashMap<>();
        List<Element> marked = new ArrayList<>();
        NodeList all = root.getElementsByTagName("*");
        for (int i = 0; i < all.getLength(); i++) {
            Element e = (Element) all.item(i);
            if ("_top".equals(e.getAttribute("target"))) {
                e.setAttribute("target", "_blank");   // a link opens next to the dashboard, not over it
            }
            if (e.hasAttribute("data-status")) {
                marked.add(e);
            }
        }
        for (Element e : marked) {
            String status = e.getAttribute("data-status");
            Box box = boxOf(e);
            boxes.put(status, box);
            root.appendChild(badge(doc, status, box, isHalf(e)));
        }
        for (AuditStatus status : AuditStatus.values()) {
            if (!boxes.containsKey(status.name())) {
                throw new IllegalStateException("the state chart does not draw " + status);
            }
        }
        this.svg = serialize(doc);
    }

    /** The inline SVG markup. */
    public String svg() {
        return svg;
    }

    /** Where each status is drawn, by status name. */
    Map<String, Box> boxes() {
        return boxes;
    }

    private static String render() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setTemplateMode(TemplateMode.XML);
        resolver.setCharacterEncoding("UTF-8");
        // Spring's engine: SpEL expressions (the plain TemplateEngine needs OGNL, which the starter leaves out)
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);

        Map<String, String> hrefs = new LinkedHashMap<>();
        Map<String, String> titles = new LinkedHashMap<>();
        for (AuditStatus s : AuditStatus.values()) {
            hrefs.put(s.name(), JAVADOC + "#" + s.name());
            titles.put(s.name(), "AuditStatus." + s.name() + " (javadoc)");
        }
        Context context = new Context();
        context.setVariable("hrefs", hrefs);
        context.setVariable("titles", titles);
        context.setVariable("enumHref", JAVADOC);
        context.setVariable("enumTitle", "enum AuditStatus (javadoc)");
        return engine.process(TEMPLATE, context);
    }

    private static boolean isHalf(Element marked) {
        return firstWithClass(marked, "rect", "half") != null;
    }

    /** The box of a status: {@code <g transform="translate(x, y)"><rect class="box" …>} or {@code <rect class="half" x y …>}. */
    static Box boxOf(Element marked) {
        Element half = firstWithClass(marked, "rect", "half");
        if (half != null) {
            return new Box(num(half, "x"), num(half, "y"), num(half, "width"), num(half, "height"));
        }
        Element rect = firstWithClass(marked, "rect", "box");
        if (rect == null) {
            throw new IllegalStateException("no box for " + marked.getAttribute("data-status"));
        }
        double dx = 0;
        double dy = 0;
        for (org.w3c.dom.Node n = rect.getParentNode(); n != null && n != marked; n = n.getParentNode()) {
            if (!(n instanceof Element g)) {
                continue;
            }
            Matcher m = TRANSLATE.matcher(g.getAttribute("transform"));
            if (m.find()) {
                dx += Double.parseDouble(m.group(1));
                dy += Double.parseDouble(m.group(2));
            }
        }
        return new Box(dx + num(rect, "x"), dy + num(rect, "y"), num(rect, "width"), num(rect, "height"));
    }

    private static Element badge(Document doc, String status, Box box, boolean half) {
        // a box: centred on its top right corner, so it covers no letter of the status; one half of a failure pair:
        // right of the pair, on its middle
        double cx = half ? box.x() + box.width() + 18 : box.x() + box.width() + 2;
        double cy = half ? box.y() + box.height() / 2 : box.y() - 2;
        Element g = doc.createElement("g");
        g.setAttribute("class", "sc-count");
        g.setAttribute("data-count", status);
        g.setAttribute("data-zero", "");
        g.setAttribute("transform", "translate(%s, %s)".formatted(fmt(cx), fmt(cy)));
        Element circle = doc.createElement("circle");
        circle.setAttribute("r", "12");
        g.appendChild(circle);
        Element text = doc.createElement("text");
        text.setAttribute("y", "4");
        text.setAttribute("text-anchor", "middle");
        text.setTextContent("0");
        g.appendChild(text);
        return g;
    }

    private static Element firstWithClass(Element parent, String tag, String cls) {
        NodeList list = parent.getElementsByTagName(tag);
        for (int i = 0; i < list.getLength(); i++) {
            Element e = (Element) list.item(i);
            if (List.of(e.getAttribute("class").split("\\s+")).contains(cls)) {
                return e;
            }
        }
        return null;
    }

    private static double num(Element e, String attr) {
        String v = e.getAttribute(attr);
        return v.isEmpty() ? 0 : Double.parseDouble(v);
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? Long.toString((long) v) : Double.toString(v);
    }

    private static Document parse(String xml) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(false);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            return f.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        } catch (Exception e) {
            throw new IllegalStateException("cannot parse the state chart", e);
        }
    }

    private static String serialize(Document doc) {
        try {
            var transformer = TransformerFactory.newInstance().newTransformer();
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
            transformer.setOutputProperty(OutputKeys.METHOD, "xml");
            StringWriter out = new StringWriter();
            transformer.transform(new DOMSource(doc.getDocumentElement()), new StreamResult(out));
            return out.toString();
        } catch (Exception e) {
            throw new IllegalStateException("cannot write the state chart", e);
        }
    }
}
