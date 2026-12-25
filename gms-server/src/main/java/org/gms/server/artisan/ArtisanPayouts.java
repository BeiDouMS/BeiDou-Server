package org.gms.server.artisan;

import com.alibaba.fastjson2.JSON;
import lombok.extern.slf4j.Slf4j;
import org.gms.util.I18nUtil;
import java.util.Objects;
import org.gms.server.artisan.ArtisanLedger.Hunt;
import org.gms.server.artisan.ArtisanLedger.Result;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 单 S9 进程使用独立于脚本树的本地发奖目录。数据库异常也能先保存凭据。
 * 回执与账号库存同事务提交。写回文件前停机时，下一次只取已提交回执。
 */
@Slf4j
@Service
public class ArtisanPayouts {
    public record Ticket(String settlementId, int accountId, int characterId, String boss,
                         String createdAt, boolean locked, int roll, int version) {
        public Ticket {
            if (accountId<=0 || characterId<=0 || accountFromId(settlementId)!=accountId
                    || roll<0 || roll>=100 || version!=1) throw new IllegalArgumentException();
            Hunt.valueOf(boss);
            Instant.parse(createdAt);
        }
    }

    public record Receipt(String result, int operatorId, String reason, int before, int after) {
        // 保存领取前后的保底计数。理由放最后，允许包含分隔符。
        String encode() {
            return result+"|"+operatorId+"|"+before+"|"+after+"|"+reason;
        }
        static Receipt decode(String value) {
            String[] a=value.split("[|]",5);
            if (a.length!=5) throw new IllegalStateException();
            return new Receipt(Result.valueOf(a[0]).name(),Integer.parseInt(a[1]),a[4],
                    Integer.parseInt(a[2]),Integer.parseInt(a[3]));
        }
    }

    public record Entry(Ticket ticket, Receipt receipt) {
        Map<String,Object> view() {
            Map<String,Object> row=new HashMap<>();
            row.put("settlementId",ticket.settlementId);
            row.put("accountId",ticket.accountId);
            row.put("characterId",ticket.characterId);
            row.put("boss",ticket.boss);
            row.put("createdAt",ticket.createdAt);
            row.put("version",ticket.version);
            row.put("selectedOnEntry",ticket.locked);
            row.put("status",receipt==null ? "PENDING":"SETTLED");
            row.put("result",receipt==null ? "":receipt.result);
            row.put("retryable",false);
            row.put("operatorId",receipt==null ? 0:receipt.operatorId);
            row.put("reason",receipt==null ? "":receipt.reason);
            if (receipt!=null) {
                row.put("pityBefore",receipt.before);
                row.put("pityAfter",receipt.after);
            }
            return row;
        }
    }

    private final ArtisanStore store;
    private final Path root;

    @Autowired
    public ArtisanPayouts(ArtisanStore store) {
        this(store, Path.of(System.getProperty("xy083.artisan.journal",
                Path.of(System.getProperty("user.home"),".xy083","artisan").toString())));
    }
    ArtisanPayouts(ArtisanStore store, Path root) {
        this.store=store;
        this.root=root.toAbsolutePath().normalize();
    }

    static int accountFromId(String id) {
        if (id==null || !id.matches("[0-9a-f]{32}")) throw new IllegalArgumentException();
        int account=HexFormat.fromHexDigits(id,0,8);
        if (account<=0) throw new IllegalArgumentException();
        return account;
    }

    private Path directory(int account,boolean pending) {
        return root.resolve(String.valueOf(account)).resolve(pending ? "pending":"history");
    }

    private Path file(String id,boolean pending) {
        return directory(accountFromId(id),pending).resolve(id+".json");
    }

    private void write(Entry entry) {
        Path path=file(entry.ticket.settlementId,entry.receipt==null);
        try {
            Files.createDirectories(path.getParent());
            Path tmp=Files.createTempFile(path.getParent(),"ticket-",".tmp");
            try {
                try (FileChannel channel=FileChannel.open(tmp,StandardOpenOption.WRITE)) {
                    ByteBuffer bytes=ByteBuffer.wrap(JSON.toJSONBytes(entry));
                    while (bytes.hasRemaining()) channel.write(bytes);
                    channel.force(true);
                }
                Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(tmp);
            }
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    private Entry read(Path path) {
        try {
            Entry entry=JSON.parseObject(Files.readAllBytes(path),Entry.class);
            if (!path.equals(file(entry.ticket.settlementId,entry.receipt==null)))
                throw new IllegalStateException();
            return entry;
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    private Entry readSafely(Path path,boolean isolate) {
        try {
            return read(path);
        } catch (RuntimeException ex) {
            // IO 故障必须重试。只有确定不可解析的记录才隔离，保留原件供人工核查。
            if (ex.getCause() instanceof IOException) throw ex;
            if (!isolate) {
                log.error(I18nUtil.getLogMessage("Artisan.failed",path.getFileName()),ex);
                return null;
            }
            try {
                Path rejected=path.getParent().getParent().resolve("blocked");
                Files.createDirectories(rejected);
                Files.move(path,rejected.resolve(UUID.randomUUID()+"-"+path.getFileName()),StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException failure) { throw new IllegalStateException(failure); }
            log.error(I18nUtil.getLogMessage("Artisan.quarantined",path.getFileName()),ex);
            return null;
        }
    }

    private List<Entry> list(int account,boolean pending,boolean isolate) {
        Path dir=directory(account,pending);
        if (Files.notExists(dir)) return List.of();
        try (var paths=Files.list(dir)) {
            return paths.filter(p->p.getFileName().toString().endsWith(".json"))
                    .map(p->readSafely(p,isolate)).filter(Objects::nonNull)
                    .sorted(Comparator.comparing((Entry e)->Instant.parse(e.ticket.createdAt))
                            .thenComparing(e->e.ticket.settlementId)).toList();
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    // 账号锁覆盖文件和事务。旧待发始终先于次日或下周发生的库存写入。
    Ticket prepare(int account,int character,Hunt hunt,Instant now,boolean selected) {
        synchronized (ArtisanWorkshop.lock(account)) {
            String id=HexFormat.of().toHexDigits(account)+UUID.randomUUID().toString().replace("-","").substring(0,24);
            Ticket ticket=new Ticket(id,account,character,hunt.name(),now.toString(),selected,
                    ThreadLocalRandom.current().nextInt(100),1);
            write(new Entry(ticket,null));
            return ticket;
        }
    }

    Result deliver(Ticket ticket) {
        int account=ticket.accountId;
        synchronized (ArtisanWorkshop.lock(account)) {
            Path done=file(ticket.settlementId,false);
            Entry entry=Files.exists(done)?readSafely(done,true):null;
            if (entry==null) entry=drain(account,ticket.settlementId,0,"");
            return Result.valueOf(entry.receipt.result);
        }
    }

    private Entry apply(Ticket ticket,int operator,String reason) {
        String id=ticket.settlementId;
        Path history=file(id,false);
        Entry done=Files.exists(history)?readSafely(history,true):null;
        if (done==null) {
            try {
                done=new Entry(ticket,store.settle(ticket,operator,reason));
            } catch (ArtisanStore.InvalidTicket ex) {
                Path rejected=root.resolve(String.valueOf(ticket.accountId)).resolve("blocked");
                try {
                    Files.createDirectories(rejected);
                    Files.move(file(id,true),rejected.resolve(id+".json"),StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException failure) { throw new IllegalStateException(failure); }
                log.error(I18nUtil.getLogMessage("Artisan.quarantined",id),ex);
                return null;
            }
            write(done);
        }
        try { Files.deleteIfExists(file(id,true)); }
        catch (IOException e) { throw new IllegalStateException(e); }
        return done;
    }

    private Entry drain(int account,String through,int operator,String reason) {
        for (Entry e:list(account,true,true)) {
            boolean match=e.ticket.settlementId.equals(through);
            // 归档成功、旧文件尚未删除时，只清掉旧文件，不重复提交或阻塞后面的人工重试。
            if (operator>0 && !match) {
                Path history=file(e.ticket.settlementId,false);
                if (!Files.exists(history) || readSafely(history,true)==null) throw new IllegalStateException();
            }
            Entry done=apply(e.ticket,match?operator:0,match?reason:"");
            if (match) {
                if (done==null) throw new IllegalStateException();
                return done;
            }
        }
        if (through!=null) throw new IllegalStateException();
        return null;
    }

    void recover(int account) {
        synchronized (ArtisanWorkshop.lock(account)) {
            drain(account,null,0,"");
        }
    }

    List<Map<String,Object>> audit(int account,int character,int limit) {
        if (limit<1 || limit>100) throw new IllegalArgumentException();
        synchronized (ArtisanWorkshop.lock(account)) {
            var result=new ArrayList<Entry>();
            for (Entry entry:list(account,true,false)) {
                Path history=file(entry.ticket.settlementId,false);
                if (!Files.exists(history) || readSafely(history,false)==null) result.add(entry);
            }
            Entry next=result.isEmpty()?null:result.getFirst();
            result.addAll(list(account,false,false).reversed());
            return result.stream().filter(e->e.ticket.characterId==character)
                    .limit(limit).map(e->{
                        var row=e.view();
                        row.put("retryable",e==next && ArtisanWorkshop.enabled());
                        return row;
                    }).toList();
        }
    }

    Entry retry(String id,int operator,String reason) {
        int account=accountFromId(id);
        if (!ArtisanWorkshop.enabled() || operator<=0 || reason==null || reason.isBlank()
                || reason.length()>80 || reason.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException();
        synchronized (ArtisanWorkshop.lock(account)) {
            if (!Files.exists(file(id,true))) throw new IllegalStateException();
            if (Files.exists(file(id,false)) && readSafely(file(id,false),true)!=null)
                throw new IllegalStateException();
            return drain(account,id,operator,reason.strip());
        }
    }
}
