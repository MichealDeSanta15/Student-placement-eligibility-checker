import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

public class WebApp {
    private static PlacementManager manager = new PlacementManager();
    private static ActivityLog activityLog = new ActivityLog("data/activity.log");

    private static final String STUDENTS_CSV = "data/students.csv";
    private static final String COMPANIES_CSV = "data/companies.csv";
    private static final String REPORT_FILE = "report.txt";

    public static void main(String[] args) {
        try {
            // Companies now come from CSV when it exists, otherwise defaults are seeded.
            if (!Files.exists(Path.of(COMPANIES_CSV))) {
                addDefaultCompanies();
                manager.saveCompaniesToCsv(COMPANIES_CSV);
            } else {
                manager.loadCompaniesFromFile(COMPANIES_CSV);
            }

            int count;
            try {
                count = manager.loadStudentsFromFile(STUDENTS_CSV);
            } catch (IOException e) {
                System.out.println("Could not read " + STUDENTS_CSV);
                System.out.println("Please run the program from the project folder (JAVA_proj).");
                return;
            }

            activityLog.start();

            HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
            server.createContext("/", WebApp::home);
            server.createContext("/check", WebApp::check);
            server.createContext("/addStudent", WebApp::addStudent);
            server.createContext("/addCompany", WebApp::addCompany);
            server.createContext("/deleteStudent", WebApp::deleteStudent);
            server.createContext("/export", WebApp::export);
            server.createContext("/style.css", WebApp::style);
            server.createContext("/script.js", WebApp::script);

            // THREAD POOL (Lectures 15-16): requests are handled concurrently instead
            // of one at a time. PlacementManager is synchronized because of this.
            server.setExecutor(Executors.newFixedThreadPool(4));

            server.start();

            System.out.println("Loaded " + count + " students from " + STUDENTS_CSV);
            System.out.println("Open http://localhost:8080 in your browser");
            System.out.println("Press Ctrl+C to stop the server");
        } catch (Exception e) {
            System.out.println("Could not start the web app: " + e.getMessage());
        }
    }

    private static void addDefaultCompanies() {
        try {
            manager.addCompany(new Company("TCS", 6.0, 1));
            manager.addCompany(new Company("Infosys", 7.0, 0));
            manager.addCompany(new Company("Amazon", 8.5, 0));
            manager.addCompany(new Company("Wipro", 6.5, 2));
        } catch (InvalidDataException e) {
            System.out.println("Error adding default company: " + e.getMessage());
        }
    }

    private static void home(HttpExchange ex) throws IOException {
        String page;
        try {
            page = readPage("index.html");
        } catch (IOException e) {
            sendText(ex, "web/index.html was not found. Run the program from the project folder.");
            return;
        }

        HashMap<String, String> query = parseForm(ex.getRequestURI().getRawQuery());
        String message = "";
        String msg = query.get("msg");
        if (msg != null) {
            String style = "msg";
            if (msg.startsWith("Could not") || msg.contains("already exists")
                    || msg.contains("not found")) {
                style = "msg error";
            }
            message = "<div class=\"" + style + "\">" + escape(msg) + "</div>";
        }

        List<Student> students = manager.getAllStudents();
        List<Company> companies = manager.getAllCompanies();

        // All row building below is a stream pipeline: map object -> HTML string,
        // then collect(joining). No manual StringBuilder loop.
        String studentRows = students.stream()
                .map(s -> "<tr><td>" + escape(s.getRollNo()) + "</td><td>" + escape(s.getName())
                        + "</td><td>" + escape(s.getBranch()) + "</td><td class=\"cgpa\">"
                        + s.getCgpa() + "</td><td class=\"num\">" + backlogPill(s.getBacklogs())
                        + "</td><td class=\"num\"><form method=\"post\" action=\"/deleteStudent\""
                        + " onsubmit=\"return confirm('Delete this student?')\">"
                        + "<input type=\"hidden\" name=\"roll\" value=\"" + escape(s.getRollNo()) + "\">"
                        + "<button class=\"btn btn-ghost btn-small\" type=\"submit\">Delete</button>"
                        + "</form></td></tr>")
                .collect(Collectors.joining("\n"));
        if (students.isEmpty()) {
            studentRows = "<tr><td colspan=\"6\">No students yet.</td></tr>";
        }

        String companyRows = companies.stream()
                .map(c -> "<tr><td>" + escape(c.getName()) + "</td><td class=\"num\">"
                        + c.getMinCgpa() + "</td><td class=\"num\">" + c.getMaxBacklogs()
                        + "</td><td class=\"num\"><span class=\"count\">"
                        + manager.countEligible(c) + "</span></td></tr>")
                .collect(Collectors.joining("\n"));
        if (companies.isEmpty()) {
            companyRows = "<tr><td colspan=\"4\">No companies yet.</td></tr>";
        }

        String studentOptions = students.stream()
                .map(s -> "<option value=\"" + escape(s.getRollNo()) + "\">"
                        + escape(s.getRollNo()) + " - " + escape(s.getName()) + "</option>")
                .collect(Collectors.joining("\n"));

        String companyOptions = companies.stream()
                .map(c -> "<option value=\"" + escape(c.getName()) + "\">"
                        + escape(c.getName()) + "</option>")
                .collect(Collectors.joining("\n"));

        List<Student> ranked = manager.getRankedStudents();
        String rankRows = java.util.stream.IntStream.range(0, ranked.size())
                .mapToObj(i -> {
                    Student s = ranked.get(i);
                    return "<tr><td class=\"num\">" + (i + 1) + "</td><td>"
                            + escape(s.getRollNo()) + "</td><td>" + escape(s.getName())
                            + "</td><td class=\"cgpa\">" + s.getCgpa()
                            + "</td><td class=\"num\">" + s.getBacklogs() + "</td></tr>";
                })
                .collect(Collectors.joining("\n"));

        String eligibleBlocks = companies.stream()
                .map(c -> {
                    List<Student> eligible = getEligible(c.getName());
                    String body;
                    if (eligible.isEmpty()) {
                        body = "<p class=\"empty\">No eligible students.</p>";
                    } else {
                        body = "<ul class=\"chips\">"
                                + eligible.stream()
                                        .map(s -> "<li class=\"chip\">" + escape(s.getName())
                                                + " <strong>" + s.getCgpa() + "</strong></li>")
                                        .collect(Collectors.joining())
                                + "</ul>";
                    }
                    return "<div class=\"company-block\">\n<div class=\"company-head\">\n"
                            + "<span class=\"company-name\">" + escape(c.getName()) + "</span>\n"
                            + "<span class=\"company-rule\">Minimum CGPA " + c.getMinCgpa()
                            + " &middot; Maximum Backlogs " + c.getMaxBacklogs() + "</span>\n"
                            + "</div>\n" + body + "\n</div>";
                })
                .collect(Collectors.joining("\n"));

        // groupingBy + counting rendered as a small table (streams, Lecture 23).
        String branchRows = manager.branchWiseCount().entrySet().stream()
                .map(e -> "<tr><td>" + escape(e.getKey()) + "</td><td class=\"num\">"
                        + e.getValue() + "</td></tr>")
                .collect(Collectors.joining("\n"));

        String topRows = manager.getTopStudents(3).stream()
                .map(s -> "<li class=\"chip\">" + escape(s.getName()) + " <strong>"
                        + s.getCgpa() + "</strong></li>")
                .collect(Collectors.joining());

        page = page.replace("{{MESSAGE}}", message);
        page = page.replace("{{STUDENT_ROWS}}", studentRows);
        page = page.replace("{{STUDENT_COUNT}}", String.valueOf(students.size()));
        page = page.replace("{{COMPANY_COUNT}}", String.valueOf(companies.size()));
        page = page.replace("{{COMPANY_ROWS}}", companyRows);
        page = page.replace("{{STUDENT_OPTIONS}}", studentOptions);
        page = page.replace("{{COMPANY_OPTIONS}}", companyOptions);
        page = page.replace("{{RANK_ROWS}}", rankRows);
        page = page.replace("{{ELIGIBLE_BLOCKS}}", eligibleBlocks);
        page = page.replace("{{BRANCH_ROWS}}", branchRows);
        page = page.replace("{{TOP_STUDENTS}}", topRows);
        page = page.replace("{{TOP_CGPA}}", String.format("%.2f", manager.topCgpa()));
        page = page.replace("{{AVG_CGPA}}", String.format("%.2f", manager.averageCgpa()));
        page = page.replace("{{NO_BACKLOG}}", String.valueOf(manager.countNoBacklog()));

        sendHtml(ex, page);
    }

    private static void check(HttpExchange ex) throws IOException {
        String page;
        try {
            page = readPage("result.html");
        } catch (IOException e) {
            sendText(ex, "web/result.html was not found. Run the program from the project folder.");
            return;
        }

        HashMap<String, String> query = parseForm(ex.getRequestURI().getRawQuery());
        String roll = text(query, "roll");
        String companyName = text(query, "company");

        String style = "no";
        String result;
        try {
            if (manager.checkEligibility(roll, companyName)) {
                style = "ok";
                result = "Student " + roll + " is ELIGIBLE for " + companyName + ".";
            } else {
                result = "Student " + roll + " is NOT ELIGIBLE for " + companyName + ".";
            }
        } catch (InvalidDataException e) {
            result = e.getMessage();
        }

        activityLog.record("CHECK roll=" + roll + " company=" + companyName);

        page = page.replace("{{CLASS}}", style);
        page = page.replace("{{RESULT}}", escape(result));
        sendHtml(ex, page);
    }

    private static void addStudent(HttpExchange ex) throws IOException {
        HashMap<String, String> form = parseForm(readBody(ex));
        String roll = text(form, "roll");
        String message;

        try {
            Student s = new Student(roll, text(form, "name"), text(form, "branch"),
                    Double.parseDouble(text(form, "cgpa")),
                    Integer.parseInt(text(form, "backlogs")));

            // Result<T> carries success + reason, so no string sniffing is needed.
            Result<Student> result = manager.addStudent(s);
            message = result.getMessage();

            if (result.isSuccess()) {
                manager.saveStudentsToCsv(STUDENTS_CSV);
                activityLog.record("ADD student " + roll);
            }
        } catch (InvalidDataException e) {
            message = "Could not add student: " + e.getMessage();
        } catch (NumberFormatException e) {
            message = "Could not add student: CGPA and backlogs must be numbers.";
        } catch (IOException e) {
            message = "Student added in memory, but CSV could not be written: " + e.getMessage();
        }

        redirect(ex, "/?msg=" + URLEncoder.encode(message, StandardCharsets.UTF_8));
    }

    private static void addCompany(HttpExchange ex) throws IOException {
        HashMap<String, String> form = parseForm(readBody(ex));
        String name = text(form, "name");
        String message;

        try {
            Company c = new Company(name, Double.parseDouble(text(form, "minCgpa")),
                    Integer.parseInt(text(form, "maxBacklogs")));

            Result<Company> result = manager.addCompany(c);
            message = result.getMessage();

            if (result.isSuccess()) {
                manager.saveCompaniesToCsv(COMPANIES_CSV);
                activityLog.record("ADD company " + name);
            }
        } catch (InvalidDataException e) {
            message = "Could not add company: " + e.getMessage();
        } catch (NumberFormatException e) {
            message = "Could not add company: CGPA and backlogs must be numbers.";
        } catch (IOException e) {
            message = "Company added in memory, but CSV could not be written: " + e.getMessage();
        }

        redirect(ex, "/?msg=" + URLEncoder.encode(message, StandardCharsets.UTF_8));
    }

    private static void deleteStudent(HttpExchange ex) throws IOException {
        HashMap<String, String> form = parseForm(readBody(ex));
        String roll = text(form, "roll");

        Result<Student> result = manager.deleteStudent(roll);
        String message = result.getMessage();

        if (result.isSuccess()) {
            try {
                manager.saveStudentsToCsv(STUDENTS_CSV);
            } catch (IOException e) {
                message = "Student deleted in memory, but CSV could not be written.";
            }
            activityLog.record("DELETE student " + roll);
        }

        redirect(ex, "/?msg=" + URLEncoder.encode(message, StandardCharsets.UTF_8));
    }

    private static void export(HttpExchange ex) throws IOException {
        String report;
        try {
            report = manager.buildReport();
            manager.exportReport(REPORT_FILE);
            manager.saveStudentsToCsv(STUDENTS_CSV);
            activityLog.record("EXPORT report + CSV");
        } catch (IOException e) {
            sendText(ex, "Could not write the report: " + e.getMessage());
            return;
        } catch (RuntimeException e) {
            sendText(ex, "Could not build the report: " + e.getMessage());
            return;
        }
        byte[] bytes = report.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
        ex.getResponseHeaders().set("Content-Disposition",
                "attachment; filename=\"placement_report.txt\"");
        ex.sendResponseHeaders(200, bytes.length);
        OutputStream os = ex.getResponseBody();
        os.write(bytes);
        os.close();
    }

    private static void style(HttpExchange ex) throws IOException {
        sendFile(ex, "style.css", "text/css; charset=UTF-8");
    }

    private static void script(HttpExchange ex) throws IOException {
        sendFile(ex, "script.js", "application/javascript; charset=UTF-8");
    }

    private static void sendFile(HttpExchange ex, String fileName, String type) throws IOException {
        try {
            byte[] bytes = Files.readAllBytes(Path.of("web", fileName));
            ex.getResponseHeaders().set("Content-Type", type);
            ex.sendResponseHeaders(200, bytes.length);
            OutputStream os = ex.getResponseBody();
            os.write(bytes);
            os.close();
        } catch (IOException e) {
            sendText(ex, "web/" + fileName + " was not found.");
        }
    }

    private static String readPage(String fileName) throws IOException {
        return Files.readString(Path.of("web", fileName), StandardCharsets.UTF_8);
    }

    private static String backlogPill(int backlogs) {
        if (backlogs == 0) {
            return "<span class=\"pill good\">0</span>";
        }
        if (backlogs <= 2) {
            return "<span class=\"pill warn\">" + backlogs + "</span>";
        }
        return "<span class=\"pill bad\">" + backlogs + "</span>";
    }

    private static List<Student> getEligible(String companyName) {
        try {
            return manager.getEligibleStudents(companyName);
        } catch (InvalidDataException e) {
            return new ArrayList<>();
        }
    }

    private static void sendHtml(HttpExchange ex, String html) throws IOException {
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        ex.sendResponseHeaders(200, bytes.length);
        OutputStream os = ex.getResponseBody();
        os.write(bytes);
        os.close();
    }

    private static void sendText(HttpExchange ex, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
        ex.sendResponseHeaders(200, bytes.length);
        OutputStream os = ex.getResponseBody();
        os.write(bytes);
        os.close();
    }

    private static void redirect(HttpExchange ex, String location) throws IOException {
        ex.getResponseHeaders().set("Location", location);
        ex.sendResponseHeaders(303, -1);
        ex.close();
    }

    private static String readBody(HttpExchange ex) throws IOException {
        return new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private static String text(HashMap<String, String> form, String key) {
        String value = form.get(key);
        if (value == null) {
            return "";
        }
        return value.trim();
    }

    private static HashMap<String, String> parseForm(String text) {
        HashMap<String, String> map = new HashMap<>();
        if (text == null || text.length() == 0) {
            return map;
        }
        String[] pairs = text.split("&");
        for (String pair : pairs) {
            String[] parts = pair.split("=");
            if (parts.length == 2) {
                map.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                        URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
            }
        }
        return map;
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        String result = value.replace("&", "&amp;");
        result = result.replace("<", "&lt;");
        result = result.replace(">", "&gt;");
        result = result.replace("\"", "&quot;");
        return result;
    }
}
