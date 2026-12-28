import java.io.*; import java.lang.management.*; import java.nio.file.*; import java.sql.*; import java.util.*;
import javax.management.*; import javax.management.remote.*;

/** Every 2 seconds: JVM, Tomcat and Hikari over JMX, MySQL status, and the CPU of java, mysqld and k6. Writes one CSV row.
 *  Args: out.csv jmxPort mysqlPort javaPid mysqldPid. Stops when the file <out.csv>.stop exists. */
public class Sampler {
    static MBeanServerConnection c;
    static Object at(String name, String a) { try { return c.getAttribute(new ObjectName(name), a); } catch (Exception e) { return ""; } }
    static double cpuSeconds(String t) { // [dd-][hh:]mm:ss.cc
        double s = 0; for (String p : t.trim().replace('-', ':').split(":")) s = s * 60 + Double.parseDouble(p); return s; }
    static String sh(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String o = new String(p.getInputStream().readAllBytes()); p.waitFor(); return o.trim(); }
    static double[] ps(String pid) { try { String[] f = sh("ps", "-o", "time=,rss=", "-p", pid).trim().split("\\s+");
        return new double[]{cpuSeconds(f[0]), Double.parseDouble(f[1]) / 1024}; } catch (Exception e) { return new double[]{Double.NaN, Double.NaN}; } }
    static String first(ObjectName q) throws Exception { var s = c.queryNames(q, null); return s.isEmpty() ? null : s.iterator().next().toString(); }

    public static void main(String[] a) throws Exception {
        var conn = JMXConnectorFactory.connect(new JMXServiceURL("service:jmx:rmi:///jndi/rmi://127.0.0.1:" + a[1] + "/jmxrmi"));
        c = conn.getMBeanServerConnection();
        String hik = first(new ObjectName("com.zaxxer.hikari:type=Pool (*")), tp = first(new ObjectName("Tomcat:type=ThreadPool,name=*"));
        var os = ManagementFactory.newPlatformMXBeanProxy(c, "java.lang:type=OperatingSystem", com.sun.management.OperatingSystemMXBean.class);
        var mem = ManagementFactory.newPlatformMXBeanProxy(c, "java.lang:type=Memory", MemoryMXBean.class);
        var th = ManagementFactory.newPlatformMXBeanProxy(c, "java.lang:type=Threading", ThreadMXBean.class);
        List<GarbageCollectorMXBean> gcs = new ArrayList<>();
        for (ObjectName n : c.queryNames(new ObjectName("java.lang:type=GarbageCollector,*"), null))
            gcs.add(ManagementFactory.newPlatformMXBeanProxy(c, n.toString(), GarbageCollectorMXBean.class));
        Connection db = DriverManager.getConnection("jdbc:mysql://127.0.0.1:" + a[2] + "/?allowPublicKeyRetrieval=true&useSSL=false", "root", "");
        Statement st = db.createStatement();
        String[] ms = {"Threads_connected", "Threads_running", "Questions", "Slow_queries", "Innodb_row_lock_waits", "Innodb_row_lock_time", "Innodb_buffer_pool_reads", "Innodb_buffer_pool_read_requests", "Innodb_data_fsyncs", "Com_commit"};
        Path stop = Path.of(a[0] + ".stop"); Files.deleteIfExists(stop);
        try (PrintWriter w = new PrintWriter(new FileWriter(a[0]), true)) {
            w.println("epoch,host_cpu,java_cpu_s,mysqld_cpu_s,k6_cpu_s,java_rss_mb,mysqld_rss_mb,k6_rss_mb,heap_mb,heap_committed_mb,threads,gc_count,gc_ms,tomcat_busy,tomcat_threads,tomcat_conns,hik_active,hik_idle,hik_pending,hik_total," + String.join(",", ms).toLowerCase());
            while (!Files.exists(stop)) {
                long t0 = System.currentTimeMillis();
                try {
                    double[] j = ps(a[3]), m = ps(a[4]), k = {0, 0};
                    for (String pid : sh("pgrep", "-x", "k6").split("\\s+")) if (!pid.isBlank()) { double[] x = ps(pid); if (!Double.isNaN(x[0])) { k[0] += x[0]; k[1] += x[1]; } }
                    long gc = 0, gt = 0; for (var g : gcs) { gc += g.getCollectionCount(); gt += g.getCollectionTime(); }
                    var h = mem.getHeapMemoryUsage(); Map<String, String> v = new HashMap<>();
                    try (ResultSet r = st.executeQuery("SHOW GLOBAL STATUS")) { while (r.next()) v.put(r.getString(1), r.getString(2)); }
                    StringBuilder b = new StringBuilder();
                    b.append(t0 / 1000.0).append(',').append(String.format("%.3f", os.getCpuLoad())).append(',').append(j[0]).append(',').append(m[0]).append(',').append(k[0])
                     .append(',').append(j[1]).append(',').append(m[1]).append(',').append(k[1]).append(',').append(h.getUsed() >> 20).append(',').append(h.getCommitted() >> 20)
                     .append(',').append(th.getThreadCount()).append(',').append(gc).append(',').append(gt)
                     .append(',').append(at(tp, "currentThreadsBusy")).append(',').append(at(tp, "currentThreadCount")).append(',').append(at(tp, "connectionCount"))
                     .append(',').append(at(hik, "ActiveConnections")).append(',').append(at(hik, "IdleConnections")).append(',').append(at(hik, "ThreadsAwaitingConnection")).append(',').append(at(hik, "TotalConnections"));
                    for (String x : ms) b.append(',').append(v.get(x));
                    w.println(b);
                } catch (Exception e) { System.err.println(t0 + " " + e); }
                Thread.sleep(Math.max(50, 2000 - (System.currentTimeMillis() - t0)));
            }
        }
        System.exit(0);
    }
}
