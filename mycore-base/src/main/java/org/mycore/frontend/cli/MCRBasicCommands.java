/*
 * This file is part of ***  M y C o R e  ***
 * See https://www.mycore.de/ for details.
 *
 * MyCoRe is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * MyCoRe is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with MyCoRe.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.mycore.frontend.cli;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jdom2.Comment;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.JDOMException;
import org.jdom2.Namespace;
import org.jdom2.filter.Filters;
import org.jdom2.input.SAXBuilder;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;
import org.mycore.common.MCRSessionMgr;
import org.mycore.common.config.MCRComponent;
import org.mycore.common.config.MCRConfiguration2;
import org.mycore.common.config.MCRConfigurationDir;
import org.mycore.common.config.MCRRuntimeComponentDetector;
import org.mycore.common.content.MCRContent;
import org.mycore.common.content.MCRFileContent;
import org.mycore.common.xml.MCRXMLParserFactory;
import org.mycore.frontend.cli.annotation.MCRCommand;
import org.mycore.frontend.cli.annotation.MCRCommandGroup;
import org.mycore.resource.MCRResourceHelper;

/**
 * This class contains the basic commands for MyCoRe Command Line and WebCLI.
 *
 * @author Robert Stephan
 */

@MCRCommandGroup(name = "Basic Commands")
public class MCRBasicCommands {

    private static final Logger LOGGER = LogManager.getLogger();

    // default value as defined in src/main/resources/configdir.template/resources/META-INF/persistence.xml
    private static final String PERSISTENCE_DEFAULT_H2_URL =
        "jdbc:h2:file:/path/to/.mycore/myapp/data/h2/mycore;AUTO_SERVER=TRUE";

    public static void setSelectedValues(List<String> values) {
        if (values == null) {
            LOGGER.info("no values selected");
        } else {
            LOGGER.info("{} values selected", values::size);
        }
        MCRSessionMgr.getCurrentSession().put("mcrSelectedValues", values);
    }

    @SuppressWarnings("unchecked")
    public static List<String> getSelectedValues() {
        List<String> values = (List<String>) MCRSessionMgr.getCurrentSession().get("mcrSelectedValues");
        if (values == null) {
            return Collections.emptyList();
        } else {
            return values;
        }
    }

    /**
     * Shows a list of commands understood by the command line interface and
     * shows their input syntax. This method implements the "help" command
     */
    @MCRCommand(syntax = "help", help = "List all possible commands.", order = 20)
    public static void listKnownCommands() {
        MCRCommandLineInterface.output("The following commands can be used:");
        MCRCommandLineInterface.output("");

        MCRCommandLineInterface
            .getKnownCommands().entrySet().stream().forEach(e -> {
                outputGroup(e.getKey());
                e.getValue().forEach(org.mycore.frontend.cli.MCRCommand::outputHelp);
            });
    }

    /**
     * Shows the help text for one or more commands.
     *
     * @param pattern
     *            the command, or a fragment of it
     */
    @MCRCommand(syntax = "help {0}", help = "Show the help text for the commands beginning with {0}.", order = 10)
    public static void listKnownCommandsBeginningWithPrefix(String pattern) {
        SortedMap<String, List<org.mycore.frontend.cli.MCRCommand>> matchingCommands = MCRCommandLineInterface
            .getKnownCommands().entrySet().stream()
            .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().stream()
                .filter(cmd -> cmd.getSyntax().contains(pattern) || cmd.getHelpText().contains(pattern))
                .collect(Collectors.toList()), (k, v) -> k, TreeMap::new));

        matchingCommands.entrySet().removeIf(e -> e.getValue().isEmpty());

        if (matchingCommands.isEmpty()) {
            MCRCommandLineInterface.output("Unknown command:" + pattern);
        } else {
            MCRCommandLineInterface.output("");

            matchingCommands.forEach((grp, cmds) -> {
                outputGroup(grp);
                cmds.forEach(org.mycore.frontend.cli.MCRCommand::outputHelp);
            });
        }
    }

    private static void outputGroup(String group) {
        MCRCommandLineInterface.output(group);
        MCRCommandLineInterface.output(new String(new char[70]).replace("\0", "-"));
        MCRCommandLineInterface.output("");
    }

    @MCRCommand(syntax = "process resource {0}",
        help = "Execute the commands listed in the resource file {0}.",
        order = 20)
    public static List<String> readCommandsResource(String resource) throws IOException {
        return MCRCommandLineInterface.readCommandsRessource(resource);
    }

    @MCRCommand(syntax = "process {0}", help = "Execute the commands listed in the text file {0}.", order = 30)
    public static List<String> readCommandsFile(String file) throws IOException {
        return MCRCommandLineInterface.readCommandsFile(file);
    }

    @MCRCommand(
        syntax = "select values {0}",
        help = "Selects the given values. {0} is interpreted as a space separated list of values.",
        order = 30)
    public static void selectValues(String values) {
        setSelectedValues(Arrays.stream(values.split("\\s")).toList());
    }
    
    @MCRCommand(
        syntax = "execute for selected {0}",
        help = "Calls the given command multiple times for all selected values." +
            " The replacement is defined by an {x}. E.g. 'execute for selected set" +
            " parent of {x} to myapp_container_00000001'",
        order = 40)
    public static List<String> executeForSelected(String command) {
        if (!command.contains("{x}")) {
            LOGGER.info("No replacement defined. Use the {x} variable in order to execute your command for all "
                + "selected values.");
            return Collections.emptyList();
        }
        return getSelectedValues()
            .stream()
            .map(value -> command.replaceAll("\\{x}", value))
            .toList();
    }

    @MCRCommand(
        syntax = "list selected",
        help = "Prints the selected values as a space separated list",
        order = 50)
    public static void listSelected() {
        LOGGER.info("List selected values");
        if (getSelectedValues().isEmpty()) {
            LOGGER.info("No Resultset to work with, use a command like \"select values {0}\"," +
                " \"select objects with solr query {0} in core {1}\" or" +
                " \"select objects with xpath {0}\" to create one");
            return;
        }
        LOGGER.info(() -> String.join(" ", getSelectedValues()));
    }
    
    @MCRCommand(syntax = "exit", help = "Stop and exit the commandline tool.", order = 40)
    public static void exit() {
        MCRCommandLineInterface.exit();
    }

    @MCRCommand(syntax = "quit", help = "Stop and exit the commandline tool.", order = 50)
    public static void quit() {
        MCRCommandLineInterface.exit();
    }

    @MCRCommand(syntax = "! {0}",
        help = "Execute the shell command {0}, for example '! ls' or '! cmd /c dir'",
        order = 60)
    public static void executeShellCommand(String command) throws Exception {
        MCRCommandLineInterface.executeShellCommand(command);
    }

    @MCRCommand(syntax = "show file {0}", help = "Show contents of local file {0}", order = 70)
    public static void show(String file) throws Exception {
        MCRCommandLineInterface.show(file);
    }

    @MCRCommand(syntax = "whoami", help = "Print the current user.", order = 80)
    public static void whoami() {
        MCRCommandLineInterface.whoami();
    }

    @MCRCommand(syntax = "show command statistics",
        help = "Show statistics on number of commands processed and execution time needed per command",
        order = 90)
    public static void showCommandStatistics() {
        MCRCommandStatistics.showCommandStatistics();
    }

    @MCRCommand(syntax = "cancel on error", help = "Cancel execution of further commands in case of error", order = 100)
    public static void cancelonError() {
        MCRCommandLineInterface.cancelOnError();
    }

    @MCRCommand(syntax = "skip on error", help = "Skip execution of failed command in case of error", order = 110)
    public static void skipOnError() {
        MCRCommandLineInterface.skipOnError();
    }

    @MCRCommand(syntax = "get uri {0} to file {1}",
        help = "Get XML content from URI {0} and save it to a local file {1}",
        order = 120)
    public static void uriToFile(String uri, String file) throws Exception {
        MCRCommandLineInterface.uriToFile(uri, file);
    }

    @MCRCommand(syntax = "create configuration directory",
        help = "Creates the MCRConfiguration directory if it does not exist.",
        order = 130)
    public static void createConfigurationDirectory() throws IOException {
        File configurationDirectory = MCRConfigurationDir.getConfigurationDirectory();
        List<File> directories = new ArrayList<>(3);
        directories.add(configurationDirectory);
        for (String dir : MCRConfiguration2.getString("MCR.ConfigurationDirectory.template.directories").orElse("")
            .split(",")) {
            if (!dir.isBlank()) {
                directories.add(new File(configurationDirectory, dir.trim()));
            }
        }
        for (File directory : directories) {
            if (!createDirectory(directory)) {
                break;
            }
        }

        for (String f : MCRConfiguration2.getString("MCR.ConfigurationDirectory.template.files").orElse("")
            .split(",")) {
            if (!f.isBlank()) {
                createSampleConfigFile(f.trim());
            }
        }
    }

    private static boolean createDirectory(File directory) {
        if (directory.exists()) {
            LOGGER.warn("Directory {} already exists.", directory::getAbsolutePath);
            return true;
        }
        if (directory.mkdirs()) {
            LOGGER.info("Successfully created directory: {}", directory::getAbsolutePath);
            return true;
        } else {
            LOGGER.warn("Due to unknown error the directory could not be created: {}", directory::getAbsolutePath);
            return false;
        }
    }

    private static void createSampleConfigFile(String path) throws IOException {
        Path configurationDirectory = MCRConfigurationDir.getConfigurationDirectory().toPath();
        Path targetFile = configurationDirectory.resolve(path);
        if (Files.exists(targetFile)) {
            LOGGER.warn("File {} already exists.", targetFile::toAbsolutePath);
            return;
        }
        if (!Files.exists(targetFile.getParent())) {
            Files.createDirectories(targetFile.getParent());
            if (!Files.exists(targetFile.getParent())) {
                throw new IOException("Could not create directory for file: " + targetFile);
            }
        }
        try (InputStream templateResource = MCRResourceHelper.getResourceAsStream("configdir.template/" + path)) {
            if (templateResource == null) {
                throw new IOException("Could not find template for " + path);
            }
            Files.copy(templateResource, targetFile);
            LOGGER.info("Created template for {} in {}", path, configurationDirectory);
        }
    }

    @MCRCommand(syntax = "reload mappings in jpa configuration file",
        help = "retrieves the mapping files from MyCoRe jars and adds them to the jpa configuration file.",
        order = 140)
    public static void reloadJPAMappings() throws IOException, JDOMException {
        File persistenceXMLFile = MCRConfigurationDir.getConfigFile("resources/META-INF/persistence.xml");
        if (Files.exists(persistenceXMLFile.toPath())) {
            SAXBuilder sb = new SAXBuilder();
            Document persistenceDoc = sb.build(persistenceXMLFile);
            // attention: non-short-circuit OR operators to execute left and right side of OR expression
            boolean modified = updatePersistenceMappings(persistenceDoc) | updatePersistenceH2JdbcUrl(persistenceDoc);
            if (modified) {
                LOGGER.warn(() -> "Updating " + persistenceXMLFile + " with new mappings.");
                XMLOutputter out = new XMLOutputter(Format.getPrettyFormat());
                try (BufferedWriter bw = Files.newBufferedWriter(persistenceXMLFile.toPath())) {
                    out.output(persistenceDoc, bw);
                }
            }
        } else {
            LOGGER.warn(() -> "The config file '" + persistenceXMLFile + "' does not exist yet!");
        }
    }

    /**
     * changes an unconfigured H2 JDBC URL,
     * that the database files are created in the current MYCORE_HOME directory
     *
     * @param persistenceDoc the persistence.xml as JDOM2 document
     * @return true if the Jdbc URL was change
     */
    private static boolean updatePersistenceH2JdbcUrl(Document persistenceDoc) {
        Namespace nsPersistence = persistenceDoc.getRootElement().getNamespace();
        Element ePersistenceUnit = persistenceDoc.getRootElement().getChild("persistence-unit", nsPersistence);
        List<Element> properties = ePersistenceUnit.getChild("properties", nsPersistence)
            .getContent(Filters.element("property", nsPersistence));
        for (Element p : properties) {
            if ("jakarta.persistence.jdbc.url".equals(p.getAttributeValue("name"))
                && PERSISTENCE_DEFAULT_H2_URL.equals(p.getAttributeValue("value"))) {
                File databaseFile = MCRConfigurationDir.getConfigFile("data/h2/mycore");
                if (databaseFile != null) {
                    p.setAttribute("value", "jdbc:h2:file:" + databaseFile.getAbsolutePath() + ";AUTO_SERVER=TRUE");
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * adds or removes mapping entries in persistence.xml,
     * that they match the defined JPA-mappings in the currently available MyCoRe components
     *
     * @param persistenceDoc - the persistence.xml as JDOM2 document
     * @return true, if the mappings changed
     * @throws IOException
     */
    @SuppressWarnings("PMD.MCR.ResourceResolver")
    private static boolean updatePersistenceMappings(Document persistenceDoc) throws IOException {
        Namespace nsPersistence = persistenceDoc.getRootElement().getNamespace();
        Element ePersistenceUnit = persistenceDoc.getRootElement().getChild("persistence-unit", nsPersistence);
        List<Element> mappingElements = ePersistenceUnit
            .getContent(Filters.element("mapping-file", nsPersistence));
        List<String> oldMappings = mappingElements.stream()
            .map(Element::getTextNormalize)
            .collect(Collectors.toList());

        boolean modified = mappingElements
            .removeIf(e -> e.getTextNormalize().endsWith("-mappings.xml")
                && MCRBasicCommands.class.getResource(
                    (e.getTextNormalize().startsWith("/") ? "" : "/") + e.getTextNormalize()) == null);

        if (modified) {
            LOGGER.warn(() -> (oldMappings.size() - mappingElements.size()) + " unknown mapping files removed.");
        }

        List<String> newMappings = new ArrayList<>();
        for (MCRComponent cmp : MCRRuntimeComponentDetector.getAllComponents()) {
            try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(cmp.getJarFile().toPath()))) {
                ZipEntry ze = zip.getNextEntry();
                while (ze != null) {
                    String zeName = ze.getName();
                    if (zeName.startsWith("META-INF/") && zeName.endsWith("-mappings.xml")
                        && !oldMappings.contains(zeName)) {
                        newMappings.add(zeName);
                    }
                    ze = zip.getNextEntry();
                }
            }
        }
        if (!newMappings.isEmpty()) {
            Comment c = new Comment(
                " mapping files, added by command 'reload mappings in jpa configuration file' ");
            ePersistenceUnit.getContent(Filters.comment()).removeIf(x -> x.getText().equals(c.getText()));
            ePersistenceUnit.addContent(0, c);

            int pos = 0;
            for (String mappingFile : newMappings) {
                Element eMappingFile = new Element("mapping-file", nsPersistence).setText(mappingFile);
                ePersistenceUnit.addContent(++pos, eMappingFile);
            }

            LOGGER.warn(() -> newMappings.size() + " mapping files added.");
            modified = true;
        }
        return modified;
    }

    /**
     * The method parse and check an XML file.
     *
     * @param fileName
     *            the location of the xml file
     */
    @MCRCommand(syntax = "check file {0}", help = "Checks the data file {0} against the XML Schema.", order = 160)
    public static boolean checkXMLFile(String fileName) throws IOException, JDOMException {
        if (!fileName.endsWith(".xml")) {
            LOGGER.warn("{} ignored, does not end with *.xml", fileName);

            return false;
        }

        File file = new File(fileName);

        if (!file.isFile()) {
            LOGGER.warn("{} ignored, is not a file.", fileName);

            return false;
        }

        LOGGER.info("Reading file {} …", file);
        MCRContent content = new MCRFileContent(file);

        MCRXMLParserFactory.getParser().parseXML(content);
        LOGGER.info("The file has no XML errors.");

        return true;
    }
}
