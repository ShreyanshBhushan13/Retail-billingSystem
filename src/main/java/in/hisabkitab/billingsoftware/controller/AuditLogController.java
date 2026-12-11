package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.entity.AuditLogEntity;
import in.hisabkitab.billingsoftware.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/admin/audit-logs")
@RequiredArgsConstructor
public class AuditLogController {
    private final AuditLogService auditLogService;

    @GetMapping
    public List<AuditLogEntity> getRecentLogs() {
        return auditLogService.getRecentLogs();
    }
}
