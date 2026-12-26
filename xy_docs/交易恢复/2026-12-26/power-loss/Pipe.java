package org.gms.server;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
public final class Pipe {
    static Connection open(String name) throws Exception {
        if(!name.matches("s9_power100_[a-f0-9]{20}")) throw new IllegalStateException("invalid test pipe");
        var cfg = new Properties();
        cfg.setProperty("user","root");
        cfg.setProperty("socketFactory","com.mysql.cj.protocol.NamedPipeSocketFactory");
        cfg.setProperty("path","\\\\.\\pipe\\"+name);
        cfg.setProperty("sslMode","DISABLED");
        cfg.setProperty("connectTimeout","3000");
        cfg.setProperty("allowPublicKeyRetrieval","false");
        var c = DriverManager.getConnection("jdbc:mysql://127.0.0.1:1/",cfg);
        try (var st = c.createStatement(); var rs = st.executeQuery("select @@datadir,@@skip_networking,@@socket,@@version,@@innodb_flush_log_at_trx_commit")) {
            if(!rs.next() || !Files.isSameFile(Path.of(rs.getString(1)), Path.of(System.getProperty("power.datadir"))) ||
              rs.getInt(2)!=1 || !name.equals(rs.getString(3)) || rs.getInt(5)!=1 || !rs.getString(4).startsWith("8.0.39")) throw new IllegalStateException("isolation check failed");
            System.out.printf("isolated=true pipe_match=true data_dir_match=true skip_networking=%d mysql=%s flush_per_commit=%d%n",rs.getInt(2),rs.getString(4),rs.getInt(5));
        } catch(Exception ex){ c.close(); throw ex; }
        return c;
    }
    public static void main(String[] args) throws Exception {
        try (var c = open(args[0]); var s = c.createStatement()) {
            if(args.length > 1 && args[1].equals("shutdown")) s.execute("SHUTDOWN");
        }
    }
}
