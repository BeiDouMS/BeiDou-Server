package com.ruoyi.web.controller.maple;

import com.ruoyi.system.domain.SysOperLog;
import com.ruoyi.system.service.ISysOperLogService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Only allowlisted metadata enters the RuoYi log. Game-side auditing precedes the business operation. */
final class GameOperationLog
{
    private final GameOperations.Rule rule;
    private final long started = System.nanoTime();
    private final String trace = UUID.randomUUID().toString().replace("-", "");
    private int code;
    private boolean binary;

    GameOperationLog(GameOperations.Rule rule)
    {
        this.rule = rule;
    }

    String trace()
    {
        return trace;
    }

    void download()
    {
        binary = "export".equals(rule.action());
    }

    void result(String value)
    {
        if (value != null && value.matches("[0-9]{1,9}")) code = Integer.parseInt(value);
    }

    void save(ISysOperLogService service, HttpServletRequest request, String actor, int status)
    {
        boolean ok = status >= 200 && status < 300 && (code == 20000 || binary);
        SysOperLog log = new SysOperLog();
        log.setTitle("Maple / " + rule.slug());
        log.setBusinessType(rule.businessType());
        log.setMethod("maple:" + rule.slug() + ":" + rule.action());
        log.setRequestMethod(rule.method());
        log.setOperatorType(1);
        log.setOperName(actor);
        log.setOperUrl("/maple-api" + rule.path());
        log.setOperIp(request.getRemoteAddr());
        log.setOperParam("ref=" + trace);
        String result = "HTTP " + status + " / " + code;
        log.setJsonResult(result);
        log.setStatus(ok ? 0 : 1);
        if (!ok) log.setErrorMsg(result);
        log.setCostTime(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
        service.insertOperlog(log);
    }
}
