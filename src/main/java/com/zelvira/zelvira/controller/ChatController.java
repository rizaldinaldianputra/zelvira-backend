package com.zelvira.zelvira.controller;

import com.zelvira.zelvira.dto.ApiResponse;
import com.zelvira.zelvira.dto.ChatMessagePayload;
import com.zelvira.zelvira.dto.ChatRoomDto;
import com.zelvira.zelvira.entity.ChatMessage;
import com.zelvira.zelvira.entity.ChatRoom;
import com.zelvira.zelvira.entity.User;
import com.zelvira.zelvira.repository.ChatMessageRepository;
import com.zelvira.zelvira.repository.ChatRoomRepository;
import com.zelvira.zelvira.repository.MerchantRepository;
import com.zelvira.zelvira.repository.OrderRepository;
import com.zelvira.zelvira.repository.UserRepository;
import com.zelvira.zelvira.service.AiChatService;
import com.zelvira.zelvira.service.MerchantContextService;
import com.zelvira.zelvira.service.WhatsAppService;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/chat")
public class ChatController {

    private final WhatsAppService whatsappService;
    private final ChatRoomRepository chatRoomRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final UserRepository userRepository;
    private final AiChatService aiChatService;
    private final SimpMessagingTemplate messagingTemplate;
    private final MerchantContextService merchantContextService;
    private final MerchantRepository merchantRepository;
    private final OrderRepository orderRepository;

    public ChatController(WhatsAppService whatsappService,
            ChatRoomRepository chatRoomRepository,
            ChatMessageRepository chatMessageRepository,
            UserRepository userRepository,
            AiChatService aiChatService,
            SimpMessagingTemplate messagingTemplate,
            MerchantContextService merchantContextService,
            MerchantRepository merchantRepository,
            OrderRepository orderRepository) {
        this.whatsappService = whatsappService;
        this.chatRoomRepository = chatRoomRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.userRepository = userRepository;
        this.aiChatService = aiChatService;
        this.messagingTemplate = messagingTemplate;
        this.merchantContextService = merchantContextService;
        this.merchantRepository = merchantRepository;
        this.orderRepository = orderRepository;
    }

    @PostMapping("/send")
    public ResponseEntity<ApiResponse<Void>> sendMessage(@RequestBody Map<String, String> request) {
        String phoneNumber = request.get("phoneNumber");
        String message = request.get("message");

        if (phoneNumber == null || message == null) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, "Phone number and message are required"));
        }

        whatsappService.sendText(phoneNumber, message);
        return ResponseEntity.ok(ApiResponse.success("Message sent successfully", null));
    }

    @GetMapping("/my-rooms")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getMyChatRooms() {
        if (merchantContextService.getCurrentPrincipal() == null) {
            return ResponseEntity.status(401).body(ApiResponse.error(401, "Silakan login terlebih dahulu."));
        }
        Long userId = merchantContextService.getCurrentPrincipal().getId();
        List<ChatRoom> rooms = chatRoomRepository.findByUserIdOrderByUpdatedAtDesc(userId);
        List<Map<String, Object>> result = rooms.stream().map(room -> {
            Map<String, Object> item = new HashMap<>();
            item.put("id", room.getId());
            item.put("roomId", room.getRoomId());
            Long mId = room.getMerchantId() != null ? room.getMerchantId() : MerchantContextService.OFFICIAL_MERCHANT_ID;
            item.put("merchantId", mId);
            merchantRepository.findById(mId).ifPresent(m -> {
                item.put("merchantName", m.getName());
                item.put("merchantSlug", m.getSlug());
                item.put("merchantLogo", m.getLogoUrl());
            });
            String lastMsg = chatMessageRepository.findTopByChatRoomIdOrderByCreatedAtDesc(room.getId())
                    .map(m -> m.getContent() != null ? m.getContent() : "[Lampiran]")
                    .orElse("Belum ada pesan");
            item.put("lastMessage", lastMsg);
            item.put("updatedAt", room.getUpdatedAt());
            return item;
        }).toList();
        return ResponseEntity.ok(ApiResponse.success("My chat rooms retrieved", result));
    }

    @PostMapping("/rooms/merchant")
    public ResponseEntity<ApiResponse<Map<String, Object>>> openMerchantChatRoom(
            @RequestBody Map<String, Object> body) {
        Long merchantId = body.get("merchantId") != null
                ? Long.valueOf(String.valueOf(body.get("merchantId")))
                : MerchantContextService.OFFICIAL_MERCHANT_ID;
        Long userId = null;
        if (merchantContextService.getCurrentPrincipal() != null) {
            userId = merchantContextService.getCurrentPrincipal().getId();
        } else if (body.get("userId") != null) {
            userId = Long.valueOf(String.valueOf(body.get("userId")));
        }
        if (userId == null) {
            return ResponseEntity.status(401).body(ApiResponse.error(401, "Silakan login untuk mulai chat dengan toko."));
        }

        final Long targetUserId = userId;
        String roomId = "merchant_" + merchantId + "_user_" + targetUserId;
        ChatRoom room = chatRoomRepository.findByRoomId(roomId)
                .orElseGet(() -> chatRoomRepository.save(ChatRoom.builder()
                        .roomId(roomId)
                        .merchantId(merchantId)
                        .userId(targetUserId)
                        .chatMode("LIVE_CS")
                        .build()));

        Map<String, Object> data = new HashMap<>();
        data.put("id", room.getId());
        data.put("roomId", room.getRoomId());
        data.put("merchantId", room.getMerchantId());
        data.put("userId", room.getUserId());
        data.put("chatMode", room.getChatMode());
        return ResponseEntity.ok(ApiResponse.success("Merchant chat room ready", data));
    }

    @GetMapping("/{roomId}/history")
    public ResponseEntity<ApiResponse<List<ChatMessage>>> getChatHistory(@PathVariable String roomId) {
        return chatRoomRepository.findByRoomId(roomId)
                .map(room -> {
                    if (merchantContextService.isAuthenticated() && !merchantContextService.isAdmin()) {
                        Long currentUserId = merchantContextService.getCurrentPrincipal().getId();
                        boolean isCustomerOwner = room.getUserId() != null && room.getUserId().equals(currentUserId);
                        if (!isCustomerOwner) {
                            merchantContextService.assertOwnership(room.getMerchantId());
                        }
                    }
                    List<ChatMessage> messages = chatMessageRepository
                            .findByChatRoomIdOrderByCreatedAtAsc(room.getId());
                    return ResponseEntity.ok(ApiResponse.success("Chat history retrieved", messages));
                })
                .orElseGet(() -> ResponseEntity.ok(ApiResponse.success("No chat history", Collections.emptyList())));
    }

    @PostMapping("/rooms/complaint")
    public ResponseEntity<ApiResponse<Map<String, Object>>> openComplaintChatRoom(
            @RequestBody Map<String, Object> body) {
        if (merchantContextService.getCurrentPrincipal() == null) {
            return ResponseEntity.status(401).body(ApiResponse.error(401, "Silakan login untuk mengajukan komplain."));
        }
        Long userId = merchantContextService.getCurrentPrincipal().getId();
        Long orderId = body.get("orderId") != null ? Long.valueOf(String.valueOf(body.get("orderId"))) : null;
        if (orderId == null) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, "orderId wajib diisi."));
        }
        var orderOpt = orderRepository.findById(orderId);
        if (orderOpt.isEmpty()) {
            return ResponseEntity.status(404).body(ApiResponse.error(404, "Pesanan tidak ditemukan."));
        }
        var order = orderOpt.get();
        if (order.getUserId() != null && !order.getUserId().equals(userId)) {
            return ResponseEntity.status(403).body(ApiResponse.error(403, "Akses ditolak untuk pesanan ini."));
        }
        if (!"COMPLETED".equalsIgnoreCase(order.getStatus())) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, "Chat komplain hanya dapat dibuka setelah status pesanan COMPLETED."));
        }
        Long mId = order.getMerchantId() != null ? order.getMerchantId() : MerchantContextService.OFFICIAL_MERCHANT_ID;
        String roomId = "complaint_order_" + orderId + "_merchant_" + mId + "_user_" + userId;
        ChatRoom room = chatRoomRepository.findByRoomId(roomId)
                .orElseGet(() -> chatRoomRepository.save(ChatRoom.builder()
                        .roomId(roomId)
                        .merchantId(mId)
                        .userId(userId)
                        .chatMode("LIVE_CS")
                        .build()));
        Map<String, Object> data = new HashMap<>();
        data.put("id", room.getId());
        data.put("roomId", room.getRoomId());
        data.put("orderId", orderId);
        data.put("merchantId", room.getMerchantId());
        data.put("userId", room.getUserId());
        return ResponseEntity.ok(ApiResponse.success("Complaint chat room ready", data));
    }

    @GetMapping("/rooms")
    public ResponseEntity<ApiResponse<List<ChatRoomDto>>> getChatRooms(
            @RequestParam(required = false) Long merchantId,
            @RequestParam(required = false) String type) {
        List<ChatRoom> rooms;
        if (merchantContextService.isAuthenticated() && !merchantContextService.isAdmin()) {
            List<Long> merchantIds = merchantContextService.getCurrentMerchantIds();
            if (merchantIds.isEmpty()) {
                return ResponseEntity.ok(ApiResponse.success("Chat rooms retrieved", Collections.emptyList()));
            }
            Long scopedMerchantId = merchantId != null && merchantIds.contains(merchantId)
                    ? merchantId
                    : merchantIds.get(0);
            rooms = chatRoomRepository.findByMerchantIdOrderByUpdatedAtDesc(scopedMerchantId);
        } else if (merchantId != null) {
            rooms = chatRoomRepository.findByMerchantIdOrderByUpdatedAtDesc(merchantId);
        } else {
            rooms = chatRoomRepository.findAllByOrderByUpdatedAtDesc();
        }
        if ("COMPLAINT".equalsIgnoreCase(type)) {
            rooms = rooms.stream().filter(r -> r.getRoomId() != null && r.getRoomId().startsWith("complaint_order_")).toList();
        } else {
            rooms = rooms.stream().filter(r -> r.getRoomId() == null || !r.getRoomId().startsWith("complaint_order_")).toList();
        }
        List<ChatRoomDto> dtos = rooms.stream().map(room -> {
            String roomId = room.getRoomId();
            String customerName = "Pelanggan (" + roomId + ")";
            String customerEmail = "";
            String customerAvatar = null;

            if (room.getUserId() != null) {
                Optional<User> userOpt = userRepository.findById(room.getUserId());
                if (userOpt.isPresent()) {
                    User user = userOpt.get();
                    customerName = user.getFullName() != null ? user.getFullName() : user.getEmail();
                    customerEmail = user.getEmail();
                    customerAvatar = user.getProfilePicture();
                }
            } else if (roomId.startsWith("user_")) {
                try {
                    Long userId = Long.parseLong(roomId.replace("user_", ""));
                    Optional<User> userOpt = userRepository.findById(userId);
                    if (userOpt.isPresent()) {
                        User user = userOpt.get();
                        customerName = user.getFullName() != null ? user.getFullName() : user.getEmail();
                        customerEmail = user.getEmail();
                        customerAvatar = user.getProfilePicture();
                    }
                } catch (Exception ignored) {
                }
            } else if (roomId.contains("@")) {
                Optional<User> userOpt = userRepository.findByEmail(roomId);
                if (userOpt.isPresent()) {
                    User user = userOpt.get();
                    customerName = user.getFullName() != null ? user.getFullName() : user.getEmail();
                    customerEmail = user.getEmail();
                    customerAvatar = user.getProfilePicture();
                }
            }

            Optional<ChatMessage> lastMsgOpt = chatMessageRepository
                    .findTopByChatRoomIdOrderByCreatedAtDesc(room.getId());
            String lastMessage = lastMsgOpt.map(m -> m.getContent() != null ? m.getContent() : "[Lampiran]")
                    .orElse("Belum ada pesan");

            return ChatRoomDto.builder()
                    .id(room.getId())
                    .roomId(room.getRoomId())
                    .customerName(customerName)
                    .customerEmail(customerEmail)
                    .customerAvatar(customerAvatar)
                    .lastMessage(lastMessage)
                    .chatMode(room.getChatMode() != null ? room.getChatMode() : "AI")
                    .updatedAt(room.getUpdatedAt())
                    .build();
        }).collect(Collectors.toList());

        return ResponseEntity.ok(ApiResponse.success("Chat rooms retrieved", dtos));
    }

    @GetMapping("/{roomId}/status")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getRoomStatus(@PathVariable String roomId) {
        String mode = chatRoomRepository.findByRoomId(roomId)
                .map(r -> r.getChatMode() != null ? r.getChatMode() : "AI")
                .orElse("AI");
        return ResponseEntity.ok(ApiResponse.success("Chat room status", Map.of(
                "roomId", roomId,
                "chatMode", mode)));
    }

    @PostMapping("/{roomId}/mode")
    public ResponseEntity<ApiResponse<Map<String, Object>>> switchChatMode(
            @PathVariable String roomId,
            @RequestBody Map<String, String> request) {
        String targetMode = request.getOrDefault("mode", "LIVE_CS").trim().toUpperCase();
        if (!"AI".equals(targetMode) && !"LIVE_CS".equals(targetMode)) {
            targetMode = "LIVE_CS";
        }

        final String finalMode = targetMode;
        ChatRoom room = chatRoomRepository.findByRoomId(roomId)
                .orElseGet(() -> ChatRoom.builder().roomId(roomId).chatMode(finalMode).build());
        room.setChatMode(finalMode);
        chatRoomRepository.save(room);

        String noticeText = "LIVE_CS".equals(finalMode)
                ? "👩‍💼 **Live Chat Customer Service Aktif**\nRuang obrolan ini sekarang terhubung langsung dengan Admin Customer Service Zelvira. Silakan tulis pesan atau kendala Kakak, tim kami akan segera membalas!"
                : "🤖 **Zelvira AI Assistant Aktif**\nRuang obrolan kembali ditangani oleh Asisten AI Zelvira. Ada produk, promo, atau informasi yang ingin Kakak cari?";

        ChatMessage noticeMsg = ChatMessage.builder()
                .chatRoom(room)
                .senderId("ZELVIRA_AI")
                .senderRole("AI")
                .content(noticeText)
                .build();
        ChatMessage savedNotice = chatMessageRepository.save(noticeMsg);

        ChatMessagePayload broadcastPayload = ChatMessagePayload.builder()
                .id(savedNotice.getId())
                .roomId(roomId)
                .senderId("ZELVIRA_AI")
                .senderRole("AI")
                .content(noticeText)
                .type(ChatMessagePayload.MessageType.MODE_CHANGE)
                .chatMode(finalMode)
                .suggestLiveChat(false)
                .createdAt(savedNotice.getCreatedAt() != null ? savedNotice.getCreatedAt().toString() : java.time.LocalDateTime.now().toString())
                .build();
        messagingTemplate.convertAndSend("/topic/room/" + roomId, broadcastPayload);

        return ResponseEntity.ok(ApiResponse.success("Chat mode updated", Map.of(
                "roomId", roomId,
                "chatMode", finalMode,
                "message", noticeText)));
    }

    @PostMapping({"/ai", "/ask"})
    public ResponseEntity<ApiResponse<AiChatService.AiChatResult>> askAi(@RequestBody Map<String, Object> request) {
        String message = request.get("message") != null ? String.valueOf(request.get("message")) : "";
        String imageUrl = request.get("imageUrl") != null ? String.valueOf(request.get("imageUrl")) : null;
        String roomId = request.get("roomId") != null ? String.valueOf(request.get("roomId")) : null;
        Long userId = null;
        if (request.get("userId") != null) {
            try {
                userId = Long.parseLong(String.valueOf(request.get("userId")));
            } catch (NumberFormatException ignored) {
            }
        }

        AiChatService.AiChatResult result = aiChatService.processCustomerMessage(message, imageUrl, roomId, userId);
        return ResponseEntity.ok(ApiResponse.success("AI response generated", result));
    }
}
