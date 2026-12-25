package org.gms.portal;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.gms.dao.mapper.PortalPlayerMapper;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/portal/v1")
@RequiredArgsConstructor
@PreAuthorize("hasRole('PORTAL')")
public class PortalPlayerController {
    private final PortalSessions sessions;
    private final PortalPlayerService players;

    public record Credentials(String username, String password) {
        @Override public String toString() { return "Credentials[redacted]"; }
    }

    @PostMapping("/auth/login")
    @PreAuthorize("permitAll()")
    public ResultBody<PortalSessions.Ticket> login(@RequestBody SubmitBody<Credentials> request,
                                                    HttpServletRequest http) {
        var input = request.getData();
        if (input == null) throw PortalErrors.invalid();
        return ResultBody.success(request, sessions.login(input.username(), input.password(), http.getRemoteAddr()));
    }

    @PostMapping("/auth/logout")
    public ResultBody<Boolean> logout(@RequestHeader("Authorization") String authorization) {
        if (!authorization.regionMatches(true, 0, "Bearer ", 0, 7)) throw PortalErrors.reject(401, "session");
        sessions.revoke(authorization.substring(7).strip());
        return ResultBody.success(true);
    }

    @GetMapping("/me")
    public ResultBody<PortalPlayerMapper.Profile> me() {
        return ResultBody.success(players.profile());
    }

    @GetMapping("/characters")
    public ResultBody<List<PortalPlayerService.CharacterView>> characters() {
        return ResultBody.success(players.characters());
    }

    @GetMapping("/characters/{cid}")
    public ResultBody<PortalPlayerService.CharacterView> character(@PathVariable("cid") int cid) {
        return ResultBody.success(players.character(cid));
    }

    @GetMapping("/characters/{cid}/inventory")
    public ResultBody<PortalPlayerService.Inventory> inventory(@PathVariable("cid") int cid) {
        return ResultBody.success(players.inventory(cid));
    }

    @GetMapping("/characters/{cid}/progress")
    public ResultBody<PortalPlayerMapper.Progress> progress(@PathVariable("cid") int cid) {
        return ResultBody.success(players.progress(cid));
    }
}
