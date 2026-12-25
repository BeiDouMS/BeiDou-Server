package org.gms.portal;

import org.gms.dao.mapper.PortalContentMapper;
import org.gms.exception.BizException;
import org.gms.service.UserDetailsImpl;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PortalContentTest {
    private final PortalContentMapper mapper = mock(PortalContentMapper.class);
    private final PortalContentService service = new PortalContentService(mapper, new PortalLimits());
    private final UserDetailsImpl actor = new UserDetailsImpl(7, "editor", "", List.of());

    @Test
    void rejectsInvalidCategoriesAndNeverMergesGameNoticesIntoEnglishArticles() {
        assertThrows(BizException.class, () -> service.articles("admin", "zh-CN", "test"));
        assertThrows(BizException.class, () -> service.list(null, null, 1, 101));
        service.articles("notice", "en-US", "test");
        verify(mapper, never()).gameNotices();
        service.articles("notice", "zh-CN", "test");
        verify(mapper).gameNotices();
    }

    @Test
    void publicationCannotBeSmuggledIntoAnEdit() {
        var bad = new PortalContentService.Draft(3L, 1, "guide", "en-US", "Guide", "Body", 10, true);
        assertThrows(BizException.class, () -> service.save(bad, actor));
        verifyNoInteractions(mapper);
    }

    @Test
    void rejectedReviewDoesNotWriteAnEvent() {
        var request = new PortalContentService.Action(3L, 1, true);
        BizException rejected = assertThrows(BizException.class, () -> service.publish(request, actor));
        assertEquals(409, rejected.getErrorCode());
        var row = ArgumentCaptor.forClass(PortalContentMapper.Write.class);
        verify(mapper).publish(row.capture());
        assertEquals(7, row.getValue().getActorId());
        assertEquals("editor", row.getValue().getActor());
        assertEquals(1, row.getValue().getVersion());
        verifyNoMoreInteractions(mapper);
    }

    @Test
    void archiveIsBoundToVersionAndRequiresItsAuditEvent() {
        var request = new PortalContentService.Action(3L, 4, null);
        when(mapper.archive(any())).thenReturn(1);
        assertThrows(BizException.class, () -> service.archive(request, actor));
        verify(mapper).logEvent(3L, 5, 7, "editor", "ARCHIVE");
    }
}
