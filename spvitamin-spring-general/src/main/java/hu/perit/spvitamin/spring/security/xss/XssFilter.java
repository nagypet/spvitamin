package hu.perit.spvitamin.spring.security.xss;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Slf4j
@RequiredArgsConstructor
public class XssFilter extends OncePerRequestFilter
{
    private final List<XssFilterExclusion> exclusions;


    /**
     * The path is compared as received: an unusual form of an excluded path will be sanitized.
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request)
    {
        return this.exclusions.stream().anyMatch(exclusion -> request.getRequestURI().equals(request.getContextPath() + exclusion.path()));
    }


    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException
    {
        filterChain.doFilter(new XssRequestWrapper(request), response);
    }
}
