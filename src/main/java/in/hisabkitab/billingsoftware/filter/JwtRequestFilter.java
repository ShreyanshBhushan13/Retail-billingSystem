package in.hisabkitab.billingsoftware.filter;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.service.impl.AppUserDetailsService;
import in.hisabkitab.billingsoftware.util.JwtUtil;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@RequiredArgsConstructor
@Component
public class JwtRequestFilter extends OncePerRequestFilter {

    private final AppUserDetailsService appUserDetailsService;
    private final JwtUtil jwtUtil;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        return path.equals("/login")
                || path.startsWith("/auth/")
                || path.startsWith("/uploads/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        final String authorizationHeader = request.getHeader("Authorization");
        String email = null;
        String jwt = null;

        try {
            if (authorizationHeader != null && authorizationHeader.startsWith("Bearer ")) {
                jwt = authorizationHeader.substring(7);
            } else if ("/admin/events/stream".equals(request.getServletPath())) {
                String queryToken = request.getParameter("token");
                if (queryToken != null && !queryToken.isBlank()) {
                    jwt = queryToken.trim();
                }
            }

            if (jwt != null && jwt.contains(".")) {
                email = jwtUtil.extractUsername(jwt);
            }

            if (email != null &&
                    SecurityContextHolder.getContext().getAuthentication() == null) {

                String storeId = jwtUtil.extractStoreId(jwt);
                UserDetails userDetails = storeId == null || storeId.isBlank()
                        ? appUserDetailsService.loadUserByUsername(email)
                        : appUserDetailsService.loadUserByUsernameAndStoreId(email, storeId);

                if (userDetails.isEnabled() && jwtUtil.validateToken(jwt, userDetails)
                        && jwtUtil.extractAuthVersion(jwt) == appUserDetailsService.loadAuthVersion(email, storeId)) {
                    if (storeId == null || storeId.isBlank()) storeId = appUserDetailsService.loadStoreId(email);
                    StoreContext.setStoreId(storeId);

                    UsernamePasswordAuthenticationToken authenticationToken =
                            new UsernamePasswordAuthenticationToken(
                                    userDetails, null, userDetails.getAuthorities());

                    authenticationToken.setDetails(
                            new WebAuthenticationDetailsSource().buildDetails(request));

                    SecurityContextHolder.getContext()
                            .setAuthentication(authenticationToken);
                }
            }

            filterChain.doFilter(request, response);
        } catch (Exception ex) {
            if (ex instanceof ServletException se) throw se;
            if (ex instanceof IOException ioe) throw ioe;
            filterChain.doFilter(request, response);
        } finally {
            StoreContext.clear();
        }
    }
}




