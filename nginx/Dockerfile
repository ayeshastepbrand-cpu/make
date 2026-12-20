FROM nginx:1.22-alpine

# Create snippets and cache directories with nginx worker ownership
RUN mkdir -p /etc/nginx/snippets /var/cache/nginx/api \
    && chown -R nginx:nginx /var/cache/nginx/api \
    && chmod 0750 /var/cache/nginx/api \
    && rm -f /etc/nginx/conf.d/default.conf

COPY nginx.conf /etc/nginx/nginx.conf
COPY snippets/ /etc/nginx/snippets/
COPY conf.d/backend.conf /etc/nginx/conf.d/backend.conf

# Adapt worker user, validate syntax against loopback, then switch upstream to Docker Compose service name
RUN sed -i 's/^user www-data;/user nginx;/' /etc/nginx/nginx.conf \
    && nginx -t \
    && sed -i 's/server 127\.0\.0\.1:8080/server stream-proxy:8080/' /etc/nginx/nginx.conf

EXPOSE 80

CMD ["nginx", "-g", "daemon off;"]
