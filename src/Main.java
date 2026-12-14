import java.io.IOException;
import java.util.List;
import java.util.Scanner;

/**
 * Console version of the placement checker.
 *
 * Same PlacementManager as the web app, so the stream/lambda logic, CSV import
 * and export are shared. The console adds a few reporting screens that use
 * streams directly (groupingBy, limit, Comparator).
 */
public class Main {
    private static PlacementManager manager = new PlacementManager();
    private static Scanner sc = new Scanner(System.in);

    private static final String STUDENTS_CSV = "data/students.csv";
    private static final String COMPANIES_CSV = "data/companies.csv";

    public static void main(String[] args) {
        addDefaultCompanies();
        loadDefaultStudents();

        int choice = 0;
        while (choice != 11) {
            showMenu();
            choice = readInt("Enter choice: ");
            System.out.println();
            if (choice == 1) {
                addStudent();
            } else if (choice == 2) {
                addCompany();
            } else if (choice == 3) {
                showAllStudents();
            } else if (choice == 4) {
                showAllCompanies();
            } else if (choice == 5) {
                checkOneStudent();
            } else if (choice == 6) {
                showEligibleList();
            } else if (choice == 7) {
                showRankedList();
            } else if (choice == 8) {
                exportReport();
            } else if (choice == 9) {
                loadFromFile();
            } else if (choice == 10) {
                showStatistics();
            } else if (choice == 11) {
                System.out.println("Exiting program. Goodbye!");
            } else {
                System.out.println("Invalid choice. Try again.");
            }
            System.out.println();
        }
        sc.close();
    }

    private static void showMenu() {
        System.out.println("===== STUDENT PLACEMENT ELIGIBILITY CHECKER =====");
        System.out.println("1. Add Student");
        System.out.println("2. Add Company");
        System.out.println("3. Show All Students");
        System.out.println("4. Show All Companies");
        System.out.println("5. Check One Student For A Company");
        System.out.println("6. Show Eligible Students For A Company");
        System.out.println("7. Show Ranked Students");
        System.out.println("8. Export Placement Report");
        System.out.println("9. Load Students From CSV File");
        System.out.println("10. Show Statistics (streams)");
        System.out.println("11. Exit");
        System.out.println("==================================================");
    }

    private static String readLine() {
        if (sc.hasNextLine()) {
            return sc.nextLine();
        }
        System.out.println();
        System.out.println("Input closed. Exiting program.");
        System.exit(0);
        return "";
    }

    private static int readInt(String message) {
        while (true) {
            System.out.print(message);
            String line = readLine();
            try {
                return Integer.parseInt(line.trim());
            } catch (NumberFormatException e) {
                System.out.println("Please enter a valid number.");
            }
        }
    }

    private static double readDouble(String message) {
        while (true) {
            System.out.print(message);
            String line = readLine();
            try {
                return Double.parseDouble(line.trim());
            } catch (NumberFormatException e) {
                System.out.println("Please enter a valid decimal number.");
            }
        }
    }

    private static String readText(String message) {
        System.out.print(message);
        return readLine().trim();
    }

    private static void addDefaultCompanies() {
        try {
            if (!manager.hasCompanies()) {
                manager.addCompany(new Company("TCS", 6.0, 1));
                manager.addCompany(new Company("Infosys", 7.0, 0));
                manager.addCompany(new Company("Amazon", 8.5, 0));
                manager.addCompany(new Company("Wipro", 6.5, 2));
            }
        } catch (InvalidDataException e) {
            System.out.println("Error adding default company: " + e.getMessage());
        }
    }

    private static void loadDefaultStudents() {
        try {
            int count = manager.loadStudentsFromFile(STUDENTS_CSV);
            System.out.println("Loaded " + count + " students from " + STUDENTS_CSV);
        } catch (IOException e) {
            System.out.println("Could not load " + STUDENTS_CSV + ": " + e.getMessage());
        }
        System.out.println();
    }

    private static void addStudent() {
        try {
            String rollNo = readText("Enter roll number: ");
            String name = readText("Enter name: ");
            String branch = readText("Enter branch: ");
            double cgpa = readDouble("Enter CGPA: ");
            int backlogs = readInt("Enter number of backlogs: ");

            Student s = new Student(rollNo, name, branch, cgpa, backlogs);
            // Result<Student> instead of a bare boolean.
            Result<Student> result = manager.addStudent(s);
            System.out.println(result.getMessage());
            if (result.isSuccess()) {
                manager.saveStudentsToCsv(STUDENTS_CSV);
            }
        } catch (InvalidDataException e) {
            System.out.println("Invalid data: " + e.getMessage());
        } catch (IOException e) {
            System.out.println("Saved in memory but the CSV could not be written: " + e.getMessage());
        }
    }

    private static void addCompany() {
        try {
            String name = readText("Enter company name: ");
            double minCgpa = readDouble("Enter minimum CGPA required: ");
            int maxBacklogs = readInt("Enter maximum allowed backlogs: ");

            Company c = new Company(name, minCgpa, maxBacklogs);
            Result<Company> result = manager.addCompany(c);
            System.out.println(result.getMessage());
            if (result.isSuccess()) {
                manager.saveCompaniesToCsv(COMPANIES_CSV);
            }
        } catch (InvalidDataException e) {
            System.out.println("Invalid data: " + e.getMessage());
        } catch (IOException e) {
            System.out.println("Saved in memory but the CSV could not be written: " + e.getMessage());
        }
    }

    private static void showAllStudents() {
        List<Student> students = manager.getAllStudents();
        if (students.isEmpty()) {
            System.out.println("No students found.");
            return;
        }
        System.out.println("Total students: " + Student.getTotalStudents());
        // forEach + method reference on an evolving interface (Person.display()).
        students.forEach(s -> {
            Person p = s;
            p.display();
            System.out.println("-----------------------------");
        });
    }

    private static void showAllCompanies() {
        List<Company> companies = manager.getAllCompanies();
        if (companies.isEmpty()) {
            System.out.println("No companies found.");
            return;
        }
        companies.forEach(c -> {
            c.display();
            System.out.println("-----------------------------");
        });
    }

    private static void checkOneStudent() {
        String rollNo = readText("Enter roll number: ");
        String companyName = readText("Enter company name: ");
        try {
            boolean ok = manager.checkEligibility(rollNo, companyName);
            System.out.println(ok ? "Result: ELIGIBLE" : "Result: NOT ELIGIBLE");
        } catch (InvalidDataException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    private static void showEligibleList() {
        String companyName = readText("Enter company name: ");
        try {
            List<Student> eligible = manager.getEligibleStudents(companyName);
            if (eligible.isEmpty()) {
                System.out.println("No eligible students for " + companyName);
                return;
            }
            System.out.println("Eligible students for " + companyName + ":");
            // IntStream + mapToObj replaces the manual "int i = 1" counter.
            eligible.stream()
                    .map(s -> s.getRollNo() + " - " + s.getName()
                            + " - CGPA: " + s.getCgpa()
                            + " - Backlogs: " + s.getBacklogs())
                    .forEach(System.out::println);
        } catch (InvalidDataException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    private static void showRankedList() {
        List<Student> ranked = manager.getRankedStudents();
        if (ranked.isEmpty()) {
            System.out.println("No students to rank.");
            return;
        }
        System.out.println("Students ranked by CGPA:");
        System.out.println(String.format("%-6s%-12s%-20s%-10s", "Rank", "Roll No", "Name", "CGPA"));
        java.util.stream.IntStream.range(0, ranked.size())
                .forEach(i -> {
                    Student s = ranked.get(i);
                    System.out.println(String.format("%-6d%-12s%-20s%-10.2f",
                            i + 1, s.getRollNo(), s.getName(), s.getCgpa()));
                });
    }

    /** New menu item: everything here is a stream terminal operation. */
    private static void showStatistics() {
        List<Student> students = manager.getAllStudents();
        if (students.isEmpty()) {
            System.out.println("No students to analyse.");
            return;
        }
        System.out.println("Students per branch:");
        manager.branchWiseCount()
                .forEach((branch, n) -> System.out.println("  " + branch + " : " + n));

        System.out.println("Backlog buckets:");
        manager.backlogBuckets()
                .forEach((bucket, n) -> System.out.println("  " + bucket + " : " + n));

        System.out.println("Distinct branches: " + manager.distinctBranches());
        System.out.printf("Average CGPA: %.2f%n", manager.averageCgpa());
        System.out.printf("Top CGPA: %.2f%n", manager.topCgpa());
        System.out.println("Students with zero backlogs: " + manager.countNoBacklog());

        System.out.println("Top 3 students by CGPA:");
        manager.getTopStudents(3).forEach(s ->
                System.out.println("  " + s.getName() + " (" + s.getCgpa() + ")"));
    }

    private static void exportReport() {
        String fileName = readText("Enter report file name (example report.txt): ");
        try {
            manager.exportReport(fileName);
            manager.saveStudentsToCsv(STUDENTS_CSV);
            System.out.println("Report exported to " + fileName);
        } catch (IOException e) {
            System.out.println("Could not write report: " + e.getMessage());
        }
    }

    private static void loadFromFile() {
        String fileName = readText("Enter CSV file name (example data/students.csv): ");
        try {
            int count = manager.loadStudentsFromFile(fileName);
            System.out.println("Loaded " + count + " students from " + fileName);
            manager.saveStudentsToCsv(STUDENTS_CSV);
        } catch (IOException e) {
            System.out.println("Could not read file: " + e.getMessage());
        }
    }
}
