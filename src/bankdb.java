import java.sql.*;
import java.util.*;

class Loan implements Comparable<Loan> {
    int userId;
    double amount;
    int priority;
    int minutesUntilInterest;
    double interestRate;
    long startTime;

    Loan(int userId, double amount, int priority, int minutesUntilInterest, double interestRate) {
        this.userId = userId;
        this.amount = amount;
        this.priority = priority;
        this.minutesUntilInterest = minutesUntilInterest;
        this.interestRate = interestRate;
        this.startTime = System.currentTimeMillis();
    }

    @Override
    public int compareTo(Loan other) {
        return Integer.compare(other.priority, this.priority);
    }
}

public class bankdb {
    private static Connection conn;
    private static Scanner sc = new Scanner(System.in);
    private static PriorityQueue<Loan> loanQueue = new PriorityQueue<>();
    private static Map<Integer, List<Integer>> transactionGraph = new HashMap<>();
    private static Map<Integer, Loan> userLoans = new HashMap<>();

    public static void main(String[] args) {
        try {
            System.out.print("Enter DB URL (e.g., jdbc:mysql://localhost:3306/bankdb): ");
            String url = sc.nextLine();
            System.out.print("Enter DB Username: ");
            String user = sc.nextLine();
            System.out.print("Enter DB Password: ");
            String pass = sc.nextLine();

            conn = DriverManager.getConnection(url, user, pass);
            System.out.println(" Connected to Database");

            while (true) {
                System.out.println("\n1. Create User\n2. Deposit\n3. Transfer\n4. Request Loan\n5. Show Graph\n6. Exit");
                int choice = sc.nextInt();
                switch (choice) {
                    case 1: createUser(); break;
                    case 2: deposit(); break;
                    case 3: transfer(); break;
                    case 4: requestLoan(); break;
                    case 5: showGraph(); break;
                    case 6: return;
                    default: System.out.println("Invalid option");
                }
            }

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void createUser() throws SQLException {
        sc.nextLine(); // Consume newline
        System.out.print("Enter name: ");
        String name = sc.nextLine();
        System.out.print("Enter initial balance: ");
        double balance = sc.nextDouble();
        PreparedStatement stmt = conn.prepareStatement("INSERT INTO users(name, balance) VALUES (?, ?)");
        stmt.setString(1, name);
        stmt.setDouble(2, balance);
        stmt.executeUpdate();
        System.out.println(" User created");
    }

    private static void deposit() throws SQLException {
        System.out.print("Enter user ID: ");
        int userId = sc.nextInt();
        System.out.print("Enter deposit amount: ");
        double amount = sc.nextDouble();
        PreparedStatement stmt = conn.prepareStatement("UPDATE users SET balance = balance + ? WHERE id = ?");
        stmt.setDouble(1, amount);
        stmt.setInt(2, userId);
        stmt.executeUpdate();
        System.out.println(" Deposit successful");
    }

    private static void transfer() throws SQLException {
        System.out.print("Sender ID: ");
        int from = sc.nextInt();
        System.out.print("Receiver ID: ");
        int to = sc.nextInt();
        System.out.print("Amount: ");
        double amount = sc.nextDouble();

        conn.setAutoCommit(false);
        try {
            PreparedStatement withdraw = conn.prepareStatement("UPDATE users SET balance = balance - ? WHERE id = ?");
            withdraw.setDouble(1, amount);
            withdraw.setInt(2, from);
            withdraw.executeUpdate();

            PreparedStatement deposit = conn.prepareStatement("UPDATE users SET balance = balance + ? WHERE id = ?");
            deposit.setDouble(1, amount);
            deposit.setInt(2, to);
            deposit.executeUpdate();

            PreparedStatement txn = conn.prepareStatement("INSERT INTO transactions(sender_id, receiver_id, amount) VALUES (?, ?, ?)");
            txn.setInt(1, from);
            txn.setInt(2, to);
            txn.setDouble(3, amount);
            txn.executeUpdate();

            transactionGraph.putIfAbsent(from, new ArrayList<>());
            transactionGraph.get(from).add(to);

            conn.commit();
            System.out.println(" Transfer successful");
        } catch (Exception e) {
            conn.rollback();
            System.out.println(" Transfer failed: " + e.getMessage());
        } finally {
            conn.setAutoCommit(true);
        }
    }

    private static void requestLoan() {
        System.out.print("Enter User ID: ");
        int uid = sc.nextInt();
        System.out.print("Enter Loan Amount: ");
        double amount = sc.nextDouble();
        System.out.print("Enter Loan Priority (1-10): ");
        int priority = sc.nextInt();
        System.out.print("Enter Interest Duration (in minutes): ");
        int minutes = sc.nextInt();
        System.out.print("Enter Interest Rate (% per month): ");
        double interestRate = sc.nextDouble();

        Loan loan = new Loan(uid, amount, priority, minutes, interestRate);
        loanQueue.add(loan);
        userLoans.put(uid, loan);

        //  Add loan to wallet immediately
        try {
            PreparedStatement stmt = conn.prepareStatement("UPDATE users SET balance = balance + ? WHERE id = ?");
            stmt.setDouble(1, amount);
            stmt.setInt(2, uid);
            stmt.executeUpdate();
            System.out.println(" ₹" + amount + " loan added to user " + uid + "'s wallet.");
        } catch (SQLException e) {
            e.printStackTrace();
            return;
        }

        //  Schedule interest deduction
        new Timer().schedule(new TimerTask() {
            @Override
            public void run() {
                double interest = (amount * interestRate * minutes) / 100;
                try {
                    PreparedStatement stmt = conn.prepareStatement("UPDATE users SET balance = balance - ? WHERE id = ?");
                    stmt.setDouble(1, interest);
                    stmt.setInt(2, uid);
                    stmt.executeUpdate();

                    // Optional: log to loans table
                    PreparedStatement log = conn.prepareStatement("INSERT INTO loans(user_id, amount, priority) VALUES (?, ?, ?)");
                    log.setInt(1, uid);
                    log.setDouble(2, interest); // Only interest
                    log.setInt(3, priority);
                    log.executeUpdate();

                    System.out.printf("\n INTEREST DEDUCTED: User %d has been charged ₹%.2f as interest after %d minutes.\n",
                            uid, interest, minutes);
                } catch (SQLException e) {
                    System.out.println(" Failed to deduct interest: " + e.getMessage());
                }
            }
        }, minutes * 60_000L); // delay in milliseconds
    }

    private static void showGraph() {
        System.out.println(" Transaction Graph:");
        for (Map.Entry<Integer, List<Integer>> entry : transactionGraph.entrySet()) {
            System.out.print("User " + entry.getKey() + " -> ");
            for (int neighbor : entry.getValue()) {
                System.out.print(neighbor + " ");
            }
            System.out.println();
        }
    }
}
