package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;

public class CacheKeyResolver {

    private final ExpressionParser parser = new SpelExpressionParser();
    private final ParameterNameDiscoverer parameterNames = new DefaultParameterNameDiscoverer();
    private final Map<String, Expression> cache = new ConcurrentHashMap<>();

    /** Evaluates the SpEL key against the method's arguments. Parameters are available as #name, #p0, #a0. */
    public String resolve(String expression, Method method, Object[] args, Object target) {
        Expression parsed = cache.computeIfAbsent(expression, parser::parseExpression);
        MethodBasedEvaluationContext context =
                new MethodBasedEvaluationContext(target, method, args, parameterNames);
        String key = parsed.getValue(context, String.class);
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException(
                    "The cache key expression '" + expression + "' evaluated to an empty value");
        }
        return key;
    }
}