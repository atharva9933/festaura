package com.festaura;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Catches FXML typos at test time: every fx:id needs a field, every #handler a method. */
class FxmlWiringTest {

    private static final String FX = "http://javafx.com/fxml";

    @Test
    void everyFxmlMatchesItsController() throws Exception {
        Path dir = Paths.get("src/main/resources/fxml");
        List<String> problems = new ArrayList<>();
        int checked = 0;
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".fxml")).toList()) {
                checked++;
                check(file.toFile(), problems);
            }
        }
        assertTrue(checked >= 10, "expected the FXML screens to be found");
        assertEquals(List.of(), problems);
    }

    private void check(File file, List<String> problems) throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);
        Document doc = dbf.newDocumentBuilder().parse(file);
        Element root = doc.getDocumentElement();
        String controllerName = root.getAttributeNS(FX, "controller");
        if (controllerName.isEmpty()) {
            problems.add(file.getName() + ": no fx:controller");
            return;
        }
        Class<?> controller = Class.forName(controllerName);
        Set<String> fields = new HashSet<>();
        for (Class<?> c = controller; c != null; c = c.getSuperclass()) {
            for (var f : c.getDeclaredFields()) fields.add(f.getName());
        }
        Set<String> methods = new HashSet<>();
        for (Method m : controller.getDeclaredMethods()) methods.add(m.getName());

        NodeList all = doc.getElementsByTagName("*");
        for (int i = 0; i < all.getLength(); i++) {
            Element e = (Element) all.item(i);
            String id = e.getAttributeNS(FX, "id");
            if (!id.isEmpty() && !fields.contains(id)) {
                problems.add(file.getName() + ": no field for fx:id=" + id);
            }
            for (String attr : List.of("onAction", "onMouseClicked")) {
                String v = e.getAttribute(attr);
                if (v.startsWith("#") && !methods.contains(v.substring(1))) {
                    problems.add(file.getName() + ": no method for " + v);
                }
            }
        }
    }

    @Test
    void stylesheetExists() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/css/app.css")) {
            assertFalse(in == null);
        }
    }
}
