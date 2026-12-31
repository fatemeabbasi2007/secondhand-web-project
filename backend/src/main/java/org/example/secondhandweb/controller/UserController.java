package org.example.secondhandweb.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.example.secondhandweb.dto.LoginRequest;
import org.example.secondhandweb.dto.MessageResponse;
import org.example.secondhandweb.dto.RegisterRequestDTO;
import org.example.secondhandweb.dto.UserDTO;
import org.example.secondhandweb.exception.ForbiddenException;
import org.example.secondhandweb.model.Advertisement;
import org.example.secondhandweb.model.User;
import org.example.secondhandweb.mapper.UserMapper;
import org.example.secondhandweb.service.UserService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

import java.util.List;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final AuthenticationManager authenticationManager;
    private final UserService userService;
    private final UserMapper userMapper;
    private final SecurityContextRepository securityContextRepository;

    public UserController(
            UserService userService,
            UserMapper userMapper,
            AuthenticationManager authenticationManager ) {

        this.userService = userService;
        this.userMapper = userMapper;
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = new HttpSessionSecurityContextRepository();
    }
//
    private User getAuthenticatedUser(HttpSession session) {

        User user = (User) session.getAttribute("user");

        if (user == null) {
            throw new ForbiddenException.NoAccessException(
                    "لطفاً ابتدا وارد سیستم شوید."
            );
        }

        return user;
    }

    // ---------------------------------------------------------
    // Current user
    // ---------------------------------------------------------

    @GetMapping("/me")
    public ResponseEntity<UserDTO> getCurrentUser(
            Authentication authentication) {

        String username = authentication.getName();

        User currentUser =
                userService.findUserByUsername(username);

        return ResponseEntity.ok(
                userMapper.toDTO(currentUser)
        );
    }

    // ---------------------------------------------------------
    // Authentication
    // ---------------------------------------------------------

    @PostMapping("/register")
    public ResponseEntity<MessageResponse> register(
            @RequestBody RegisterRequestDTO request) {

        userService.registerUser(request);

        return ResponseEntity.ok(
                new MessageResponse(
                        "ثبت‌نام با موفقیت انجام شد"
                )
        );
    }

    @PostMapping("/login")
    public ResponseEntity<UserDTO> login(
            @RequestBody LoginRequest loginRequest,
            HttpServletRequest request,
            HttpServletResponse response) {

        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        loginRequest.username(), loginRequest.password()));

        if (request.getSession(false) != null) {
            request.changeSessionId();   // prevents session fixation
        }

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        securityContextRepository.saveContext(context, request, response);

        User user = userService.findUserByUsername(authentication.getName());

        // Stopgap: Advertisement/Chat/Review/FileUpload controllers still read this
        request.getSession().setAttribute("user", user);

        return ResponseEntity.ok(userMapper.toDTO(user));
    }

    @PostMapping("/logout")
    public ResponseEntity<MessageResponse> logout(
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {

        new SecurityContextLogoutHandler()
                .logout(request, response, authentication);

        return ResponseEntity.ok(
                new MessageResponse(
                        "خروج از سیستم موفقیت‌آمیز بود."
                )
        );
    }

    // ---------------------------------------------------------
    // Favorites
    // ---------------------------------------------------------

    @PostMapping("/me/favorites/{adId}")
    public ResponseEntity<MessageResponse> addToFavorites(
            @PathVariable String adId,
            HttpSession session) {

        User currentUser = getAuthenticatedUser(session);

        userService.addAdvertisementToFavorites(
                currentUser,
                adId
        );

        return ResponseEntity.ok(
                new MessageResponse(
                        "با موفقیت به علاقه‌مندی‌ها اضافه شد"
                )
        );
    }

    @DeleteMapping("/me/favorites/{adId}")
    public ResponseEntity<MessageResponse> removeFromFavorites(
            @PathVariable String adId,
            HttpSession session) {

        User currentUser = getAuthenticatedUser(session);

        userService.removeAdvertisementFromFavorites(
                currentUser,
                adId
        );

        return ResponseEntity.ok(
                new MessageResponse(
                        "با موفقیت از علاقه‌مندی‌ها حذف شد"
                )
        );
    }

    @GetMapping("/me/favorites")
    public ResponseEntity<List<Advertisement>> getFavorites(
            HttpSession session) {

        User currentUser = getAuthenticatedUser(session);

        List<Advertisement> favorites =
                userService.getUserFavoriteAdIds(currentUser);

        return ResponseEntity.ok(favorites);
    }

    // ---------------------------------------------------------
    // Admin
    // ---------------------------------------------------------

    @GetMapping("/admin/all-users")
    public ResponseEntity<List<UserDTO>> getAllUsersForAdmin(
            HttpSession session) {

        User currentUser = getAuthenticatedUser(session);

        List<UserDTO> users = userService
                .getAllUsersForAdmin(currentUser)
                .stream()
                .map(userMapper::toDTO)
                .toList();

        return ResponseEntity.ok(users);
    }

    @PatchMapping("/admin/block/{userId}")
    public ResponseEntity<MessageResponse> blockUser(
            @PathVariable String userId,
            HttpSession session) {

        User currentUser = getAuthenticatedUser(session);

        userService.blockUser(
                userId,
                currentUser
        );

        return ResponseEntity.ok(
                new MessageResponse(
                        "کاربر با موفقیت مسدود شد"
                )
        );
    }

    @PatchMapping("/admin/unblock/{userId}")
    public ResponseEntity<MessageResponse> unblockUser(
            @PathVariable String userId,
            HttpSession session) {

        User currentUser = getAuthenticatedUser(session);

        userService.unblockUser(
                userId,
                currentUser
        );

        return ResponseEntity.ok(
                new MessageResponse(
                        "کاربر با موفقیت رفع مسدودیت شد"
                )
        );
    }
}