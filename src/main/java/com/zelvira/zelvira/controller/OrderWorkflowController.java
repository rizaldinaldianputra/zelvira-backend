package com.zelvira.zelvira.controller;

import com.zelvira.zelvira.entity.Order;
import com.zelvira.zelvira.entity.User;
import com.zelvira.zelvira.repository.OrderRepository;
import com.zelvira.zelvira.repository.UserRepository;
import com.zelvira.zelvira.service.MerchantContextService;
import com.zelvira.zelvira.service.OrderWorkflowService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/workflow/orders/tasks")
public class OrderWorkflowController {

    private final OrderWorkflowService workflowService;
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final MerchantContextService merchantContextService;

    public OrderWorkflowController(OrderWorkflowService workflowService, UserRepository userRepository,
            OrderRepository orderRepository, MerchantContextService merchantContextService) {
        this.workflowService = workflowService;
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
        this.merchantContextService = merchantContextService;
    }

    @GetMapping("/admin")
    public ResponseEntity<List<Map<String, Object>>> getAdminTasks(Authentication authentication) {
        if (authentication == null) {
            return ResponseEntity.ok(new ArrayList<>());
        }
        User user = userRepository.findByEmail(authentication.getName()).orElse(null);
        List<String> groups = new ArrayList<>();
        if (user != null && user.getTaskGroup() != null) {
            groups.add(user.getTaskGroup());
        }
        // Include default and administrative candidate groups defined in BPMN
        groups.add("ADMIN");
        groups.add("ORDER_PROCESSOR");
        groups.add("SHIPPING");
        groups.add("CUSTOMER_SERVICE");

        List<Map<String, Object>> tasks = workflowService.getTasksByGroups(groups);
        // Admin hanya mengelola task Merchant #1 (Zelvira Official), merchant hanya melihat task tokonya sendiri
        final List<Long> allowedMerchantIds = merchantContextService.isAdmin()
                ? List.of(MerchantContextService.OFFICIAL_MERCHANT_ID)
                : merchantContextService.getCurrentMerchantIds();
        if (allowedMerchantIds.isEmpty()) {
            return ResponseEntity.ok(new ArrayList<>());
        }
        tasks = tasks.stream().filter(task -> {
            Object orderIdObj = task.get("orderId");
            if (orderIdObj == null && task.get("variables") instanceof Map<?, ?> vars) {
                orderIdObj = vars.get("orderId");
            }
            if (orderIdObj == null) return false;
            try {
                Long orderId = Long.valueOf(String.valueOf(orderIdObj));
                return orderRepository.findById(orderId)
                        .filter(o -> o.getMerchantId() != null && allowedMerchantIds.contains(o.getMerchantId()))
                        // Pesanan yang belum dibayar (PENDING) atau sudah dibatalkan tidak masuk task proses
                        .filter(o -> {
                            String st = o.getStatus() != null ? o.getStatus().toUpperCase() : "";
                            return !"PENDING".equals(st) && !"WAITING_PAYMENT".equals(st) && !"CANCELLED".equals(st) && !"EXPIRED".equals(st);
                        })
                        .isPresent();
            } catch (Exception e) {
                return false;
            }
        }).toList();
        return ResponseEntity.ok(tasks);
    }

    @GetMapping("/user")
    public ResponseEntity<List<Map<String, Object>>> getUserTasks(Authentication authentication) {
        if (authentication == null) {
            return ResponseEntity.ok(new ArrayList<>());
        }
        return ResponseEntity.ok(workflowService.getUserTasks(authentication.getName()));
    }

    @PostMapping("/{taskId}/complete")
    public ResponseEntity<Void> completeTask(
            @PathVariable String taskId,
            @RequestBody Map<String, Object> variables) {
        if (!merchantContextService.isAdmin()) {
            List<Long> merchantIds = merchantContextService.getCurrentMerchantIds();
            if (merchantIds.isEmpty()) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.FORBIDDEN, "Akses ditolak untuk task pesanan ini.");
            }
            Object orderIdObj = variables != null ? variables.get("orderId") : null;
            if (orderIdObj != null) {
                Long orderId = Long.valueOf(String.valueOf(orderIdObj));
                Order order = orderRepository.findById(orderId).orElse(null);
                if (order != null && order.getMerchantId() != null && !merchantIds.contains(order.getMerchantId())) {
                    throw new org.springframework.web.server.ResponseStatusException(
                            org.springframework.http.HttpStatus.FORBIDDEN, "Akses ditolak: pesanan ini milik merchant lain.");
                }
            }
        }
        workflowService.completeTask(taskId, variables);
        return ResponseEntity.ok().build();
    }
}
