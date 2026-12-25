package org.gms.portal;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.gms.dao.mapper.PortalContentMapper.Article;
import org.gms.dao.mapper.PortalContentMapper.Published;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.service.UserDetailsImpl;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class PortalContentController {
    private final PortalContentService service;

    @GetMapping("/portal/v1/public/articles")
    public ResultBody<List<Published>> publicArticles(
            @RequestParam(name = "category", defaultValue = "notice") String category,
            @RequestParam(name = "locale", defaultValue = "zh-CN") String locale,
            HttpServletRequest request) {
        return ResultBody.success(service.articles(category, locale, request.getRemoteAddr()));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/management/v1/content/list")
    public ResultBody<PortalContentService.Page> list(
            @RequestParam(name = "category", required = false) String category,
            @RequestParam(name = "locale", required = false) String locale,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return ResultBody.success(service.list(category, locale, page, size));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/management/v1/content/save")
    public ResultBody<Article> save(@RequestBody SubmitBody<PortalContentService.Draft> request,
                                    @AuthenticationPrincipal UserDetailsImpl actor) {
        return ResultBody.success(request, service.save(request.getData(), actor));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/management/v1/content/publish")
    public ResultBody<Article> publish(@RequestBody SubmitBody<PortalContentService.Action> request,
                                       @AuthenticationPrincipal UserDetailsImpl actor) {
        return ResultBody.success(request, service.publish(request.getData(), actor));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/management/v1/content/delete")
    public ResultBody<Boolean> delete(@RequestBody SubmitBody<PortalContentService.Action> request,
                                       @AuthenticationPrincipal UserDetailsImpl actor) {
        service.archive(request.getData(), actor);
        return ResultBody.success(request, true);
    }
}
