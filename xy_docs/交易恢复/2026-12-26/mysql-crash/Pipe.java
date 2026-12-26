package org.gms.server;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.*;
import java.util.Properties;

final class Pipe {
    private static String uuid;
    static String name;
    private static final Path PID=Path.of("test.pid");
    private static final Path DATA=Path.of("mysql-data");

    static long verify(Connection con) throws Exception {
        String query="SELECT @@datadir,@@pid_file,@@socket,@@skip_networking,@@innodb_flush_log_at_trx_commit,"
            +"@@sync_binlog,@@log_bin,@@server_uuid,@@version";
        try(var st=con.createStatement();var r=st.executeQuery(query)) {
            if(!r.next() || !Files.isSameFile(Path.of(r.getString(1)),DATA)
               || !Files.isSameFile(Path.of(r.getString(2)),PID) || !name.equals(r.getString(3))
               || r.getInt(4)!=1 || r.getInt(5)!=1 || r.getInt(6)!=1 || r.getInt(7)!=1)
                throw new SQLException("Isolation or durability mismatch");
            if(uuid==null) uuid=r.getString(8);
            if(!uuid.equals(r.getString(8)))throw new SQLException("Restart changed server identity");
            if(!r.getString(9).startsWith("8.0."))throw new SQLException("Expected MySQL 8.0");
            return Long.parseLong(Files.readString(PID).trim());
        }
    }
    static Connection open() throws Exception {
        if(!name.matches("s9_dbtest_[a-f0-9]{24}"))throw new IllegalStateException("Bad test pipe");
        var cfg=new Properties();
        cfg.setProperty("user","root");
        cfg.setProperty("socketFactory","com.mysql.cj.protocol.NamedPipeSocketFactory");
        cfg.setProperty("path","\\\\.\\pipe\\"+name);
        cfg.setProperty("sslMode","DISABLED");
        cfg.setProperty("connectTimeout","4000");
        cfg.setProperty("autoReconnect","false");
        var con=DriverManager.getConnection("jdbc:mysql://127.0.0.1:1/",cfg);
        try {verify(con);}catch(Exception e){con.close(); throw e;}
        return con;
    }
    static void mark(Connection con,String event) throws Exception {
        var pid=verify(con);
        var file=Path.of(event+".tmp");
        Files.writeString(file,pid+"\n"+uuid+"\n"+event+"\n");
        Files.move(file,Path.of(event+".ready"),StandardCopyOption.ATOMIC_MOVE);
    }
    public static void main(String[] args)throws Exception{
        name=args[0];
        try(var c=open(); var st=c.createStatement()){
            if(verify(c)!=Long.parseLong(args[1]))throw new SQLException("PID mismatch");
            st.execute("SHUTDOWN");
        }
    }
}
