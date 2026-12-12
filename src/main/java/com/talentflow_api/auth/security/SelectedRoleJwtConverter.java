package com.talentflow_api.auth.security;

import com.talentflow_api.common.security.AppRole;
import java.util.List;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class SelectedRoleJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        String roleName = jwt.getClaimAsString("role");
        if (roleName == null || roleName.isBlank()) {
            throw new BadCredentialsException("Token has no selected role");
        }
        AppRole role;
        try {
            role = AppRole.valueOf(roleName);
        } catch (IllegalArgumentException exception) {
            throw new BadCredentialsException("Token role is not recognized");
        }
        return new JwtAuthenticationToken(
                jwt, List.of(new SimpleGrantedAuthority("ROLE_" + role.name())), jwt.getSubject());
    }
}
