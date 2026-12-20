package com.example.cafe.user.controller;

import com.cafe.common.security.RequirePerm;
import com.cafe.common.web.AuthContext;
import com.example.cafe.user.dto.Dtos.ApprovalCode;
import com.example.cafe.user.dto.Dtos.ApprovalRequest;
import com.example.cafe.user.service.ApprovalService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/approvals")
public class ApprovalController {
    private final ApprovalService approvals;

    public ApprovalController(ApprovalService approvals) {
        this.approvals = approvals;
    }

    @RequirePerm("APPROVAL_ISSUE")
    @PostMapping
    public ResponseEntity<ApprovalCode> issue(AuthContext user, @Valid @RequestBody ApprovalRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(approvals.issue(req, user));
    }
}
