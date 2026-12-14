import java.io.IOException;
import java.io.BufferedWriter;
import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Business logic for students and companies.
 *
 * THREAD SAFETY (Lectures 15-16):
 *   WebApp now serves requests from a thread pool, so several request threads can
 *   touch this class at the same time. Every public method is synchronized on the
 *   same monitor (the instance), which makes the class a "monitor" and guarantees
 *   that the duplicate check and the insert happen atomically.
 *
 * STREAMS (Lectures 21-23):
 *   Filtering, sorting and grouping are declarative. One plain loop is kept on
 *   purpose in loadStudentsFromFile because it reads line-by-line from disk and
 *   has to report the line number of bad rows.
 */
public class PlacementManager {
    private final List<Student> students;
    private final LinkedHashMap<String, Company> companies;

    public PlacementManager() {
        // Diamond operator (Lecture 24): type arguments inferred from the variable.
        this.students = new ArrayList<>();
        this.companies = new LinkedHashMap<>();
    }

    /**
     * Adds a student. Returns a generic Result<Student> so the caller gets both a
     * yes/no answer and the reason, without parsing strings.
     */
    public synchronized Result<Student> addStudent(Student student) {
        if (findStudent(student.getRollNo()) != null) {
            return Result.failure("Roll number " + student.getRollNo() + " already exists.", student);
        }
        students.add(student);
        return Result.success("Student " + student.getRollNo() + " added.", student);
    }

    public synchronized Result<Company> addCompany(Company company) {
        if (findCompany(company.getName()) != null) {
            return Result.failure("Company " + company.getName() + " already exists.", company);
        }
        companies.put(key(company.getName()), company);
        return Result.success("Company " + company.getName() + " added.", company);
    }

    /**
     * Deletes a student. The "D" in CRUD, and a chance to show removeIf + a lambda.
     */
    public synchronized Result<Student> deleteStudent(String rollNo) {
        Student found = findStudent(rollNo);
        if (found == null) {
            return Result.failure("Student not found: " + rollNo, null);
        }
        students.removeIf(s -> s.getRollNo().equalsIgnoreCase(rollNo));
        return Result.success("Student " + rollNo + " deleted.", found);
    }

    /** Finds a student case-insensitively. Uses a stream + findFirst + orElse. */
    public synchronized Student findStudent(String rollNo) {
        if (rollNo == null) {
            return null;
        }
        return students.stream()
                .filter(s -> s.getRollNo().equalsIgnoreCase(rollNo.trim()))
                .findFirst()
                .orElse(null);
    }

    /** Company lookup is case-insensitive too, so "tcs" and "TCS" are the same company. */
    public synchronized Company findCompany(String companyName) {
        if (companyName == null) {
            return null;
        }
        return companies.get(key(companyName));
    }

    /** Normalised map key: avoids duplicate "TCS" / "tcs" entries. */
    private String key(String name) {
        return name.trim().toUpperCase();
    }

    /**
     * Returns a read-only view. Returning the live list would let a caller add or
     * remove students and bypass the duplicate check, and it is unsafe once several
     * threads read it.
     */
    public synchronized List<Student> getAllStudents() {
        return Collections.unmodifiableList(new ArrayList<>(students));
    }

    public synchronized List<Company> getAllCompanies() {
        return new ArrayList<>(companies.values());
    }

    public synchronized boolean checkEligibility(String rollNo, String companyName)
            throws InvalidDataException {
        Student student = findStudent(rollNo);
        if (student == null) {
            throw new InvalidDataException("Student not found: " + rollNo);
        }
        Company company = findCompany(companyName);
        if (company == null) {
            throw new InvalidDataException("Company not found: " + companyName);
        }
        EligibilityRule rule = company;          // polymorphism via the interface
        return rule.isEligible(student);
    }

    public synchronized List<Student> getEligibleStudents(String companyName)
            throws InvalidDataException {
        Company company = findCompany(companyName);
        if (company == null) {
            throw new InvalidDataException("Company not found: " + companyName);
        }
        return filterEligible(company);
    }

    /**
     * Stream pipeline: filter -> sorted -> collect.
     * `company::isEligible` is a METHOD REFERENCE to the interface method.
     */
    private List<Student> filterEligible(Company company) {
        return students.stream()
                .filter(company::isEligible)
                .sorted()
                .collect(Collectors.toList());
    }

    /** Natural ordering comes from Student.compareTo (CGPA desc, then roll no). */
    public synchronized List<Student> getRankedStudents() {
        return students.stream()
                .sorted()
                .collect(Collectors.toList());
    }

    /** Explicit Comparator version, useful to demonstrate the difference from Comparable. */
    public synchronized List<Student> getRankedByBranchThenCgpa() {
        return students.stream()
                .sorted(Comparator.comparing(Student::getBranch)
                        .thenComparing(Comparator.comparingDouble(Student::getCgpa).reversed()))
                .collect(Collectors.toList());
    }

    /** Top N students: limit() is a short-circuiting intermediate operation. */
    public synchronized List<Student> getTopStudents(int count) {
        return students.stream()
                .sorted(Comparator.comparingDouble(Student::getCgpa).reversed())
                .limit(count)
                .collect(Collectors.toList());
    }

    /** Highest CGPA via a bounded generic helper (Generics, Lecture 24). */
    public synchronized double topCgpa() {
        Student best = CollectionUtil.maxOf(new ArrayList<>(students));
        return best == null ? 0.0 : best.getCgpa();
    }

    public synchronized long countNoBacklog() {
        return students.stream()
                .filter(s -> s.getBacklogs() == 0)
                .count();
    }

    public synchronized double averageCgpa() {
        return students.stream()
                .mapToDouble(Student::getCgpa)
                .average()
                .orElse(0.0);
    }

    public synchronized long countEligible(Company company) {
        return students.stream()
                .filter(company::isEligible)
                .count();
    }

    /**
     * groupingBy + counting: one pass gives the per-branch count, which is then
     * displayed on the dashboard. distinct() is used to be sure branches are unique.
     */
    public synchronized Map<String, Long> branchWiseCount() {
        return students.stream()
                .collect(Collectors.groupingBy(Student::getBranch,
                        java.util.TreeMap::new,
                        Collectors.counting()));
    }

    /** distinct() demonstration: the branches present in the data. */
    public synchronized List<String> distinctBranches() {
        return students.stream()
                .map(Student::getBranch)
                .distinct()
                .sorted()
                .collect(Collectors.toList());
    }

    /** Backlog counts bucketed: 0, 1, 2, 3+. partitioningBy would only split in two. */
    public synchronized Map<String, Long> backlogBuckets() {
        return students.stream()
                .collect(Collectors.groupingBy(
                        s -> s.getBacklogs() == 0 ? "0" : s.getBacklogs() == 1 ? "1"
                                : s.getBacklogs() == 2 ? "2" : "3+",
                        () -> new java.util.TreeMap<>(),
                        Collectors.counting()));
    }

    /**
     * The report is built with streams: map each student to a formatted line and
     * join the lines. Compare with the old StringBuilder + while(iterator) version.
     */
    public synchronized String buildReport() {
        List<Student> ranked = getRankedStudents();
        String header = String.format("%-6s %-12s %-20s %-10s %-8s %-8s%n",
                "Rank", "Roll No", "Name", "Branch", "CGPA", "Backlogs");

        StringBuilder sb = new StringBuilder();
        sb.append("STUDENT PLACEMENT REPORT\n");
        sb.append("Total Students: ").append(students.size()).append('\n');
        sb.append("Total Companies: ").append(companies.size()).append('\n');
        sb.append(String.format("Average CGPA: %.2f%n", averageCgpa()));
        sb.append("\nRANKED STUDENT LIST\n");
        sb.append(header);

        // IntStream over indexes so the rank number can be used in the format.
        String rows = java.util.stream.IntStream.range(0, ranked.size())
                .mapToObj(i -> {
                    Student s = ranked.get(i);
                    return String.format("%-6d %-12s %-20s %-10s %-8.2f %-8d%n",
                            i + 1, s.getRollNo(), s.getName(), s.getBranch(),
                            s.getCgpa(), s.getBacklogs());
                })
                .collect(Collectors.joining());
        sb.append(rows);

        sb.append("\nCOMPANY WISE ELIGIBLE STUDENTS\n");
        for (Company company : getAllCompanies()) {
            List<Student> eligible = filterEligible(company);
            sb.append("\nCompany: ").append(company.getName())
                    .append(" (Minimum CGPA: ").append(company.getMinCgpa())
                    .append(", Maximum Backlogs: ").append(company.getMaxBacklogs()).append(")\n");
            sb.append("Eligible Count: ").append(eligible.size()).append('\n');

            String lines = eligible.stream()
                    .map(s -> "  " + s.getRollNo() + "  " + s.getName()
                            + "  CGPA: " + s.getCgpa()
                            + "  Backlogs: " + s.getBacklogs() + "\n")
                    .collect(Collectors.joining());
            sb.append(lines);
        }
        return sb.toString();
    }

    /** Writes the report. try-with-resources replaces the old try/finally close(). */
    public void exportReport(String fileName) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(Path.of(fileName),
                StandardCharsets.UTF_8)) {
            writer.write(buildReport());
        }
    }

    /**
     * CSV EXPORT (Lectures 25-27): collection -> text file.
     * Called after every successful add so the CSV stays in sync with memory.
     */
    public synchronized void saveStudentsToCsv(String fileName) throws IOException {
        List<String> lines = students.stream()
                .map(s -> s.getRollNo() + "," + s.getName() + "," + s.getBranch() + ","
                        + String.format("%.2f", s.getCgpa()) + "," + s.getBacklogs())
                .collect(Collectors.toList());

        try (BufferedWriter writer = Files.newBufferedWriter(Path.of(fileName),
                StandardCharsets.UTF_8)) {
            for (String line : lines) {
                writer.write(line);
                writer.newLine();
            }
        }
    }

    /** CSV EXPORT for companies, so the four defaults are no longer hardcoded. */
    public synchronized void saveCompaniesToCsv(String fileName) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(Path.of(fileName),
                StandardCharsets.UTF_8)) {
            for (Company c : companies.values()) {
                writer.write(c.getName() + "," + String.format("%.2f", c.getMinCgpa())
                        + "," + c.getMaxBacklogs());
                writer.newLine();
            }
        }
    }

    /** CSV IMPORT for students. try-with-resources + a line counter for error messages. */
    public synchronized int loadStudentsFromFile(String fileName) throws IOException {
        int count = 0;
        int lineNo = 0;

        try (BufferedReader br = Files.newBufferedReader(Path.of(fileName),
                StandardCharsets.UTF_8)) {
            String line = br.readLine();
            while (line != null) {
                lineNo++;
                if (!line.trim().isEmpty()) {
                    count += loadStudentLine(line, lineNo);
                }
                line = br.readLine();
            }
        }
        return count;
    }

    private int loadStudentLine(String line, int lineNo) {
        String[] parts = line.split(",");
        if (parts.length != 5) {
            System.out.println("Skipped line " + lineNo + " (expected 5 columns): " + line);
            return 0;
        }
        try {
            if (findStudent(parts[0].trim()) != null) {
                System.out.println("Skipped duplicate roll number on line " + lineNo + ": "
                        + parts[0].trim());
                return 0;
            }
            Student s = new Student(parts[0].trim(), parts[1].trim(), parts[2].trim(),
                    Double.parseDouble(parts[3].trim()),
                    Integer.parseInt(parts[4].trim()));
            addStudent(s);
            return 1;
        } catch (InvalidDataException | NumberFormatException e) {
            System.out.println("Skipped line " + lineNo + " (" + e.getMessage() + "): " + line);
            return 0;
        }
    }

    /** CSV IMPORT for companies: name,minCgpa,maxBacklogs. */
    public synchronized int loadCompaniesFromFile(String fileName) throws IOException {
        int count = 0;
        int lineNo = 0;
        try (BufferedReader br = Files.newBufferedReader(Path.of(fileName),
                StandardCharsets.UTF_8)) {
            String line = br.readLine();
            while (line != null) {
                lineNo++;
                if (!line.trim().isEmpty()) {
                    String[] parts = line.split(",");
                    if (parts.length == 3) {
                        try {
                            Company c = new Company(parts[0].trim(),
                                    Double.parseDouble(parts[1].trim()),
                                    Integer.parseInt(parts[2].trim()));
                            if (addCompany(c).isSuccess()) {
                                count++;
                            }
                        } catch (InvalidDataException | NumberFormatException e) {
                            System.out.println("Skipped company line " + lineNo + ": " + line);
                        }
                    }
                }
                line = br.readLine();
            }
        }
        return count;
    }

    public synchronized boolean hasCompanies() {
        return !companies.isEmpty();
    }
}
