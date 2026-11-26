# syntax=docker/dockerfile:1.7
FROM node:22-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY . .
RUN npm run build

FROM nginxinc/nginx-unprivileged:1.30.6-alpine3.24
# The pinned base image predates newer Alpine security fixes, and it pins nginx plus four optional nginx modules (geoip,
# image-filter, njs, xslt) that this site does not load. Alpine has no 1.30.7 build of those modules yet, so remove them
# and upgrade nginx within the same 1.30 stable line. Then return to the non-root user.
USER root
RUN apk upgrade --no-cache \
    && apk del nginx-module-geoip nginx-module-image-filter nginx-module-njs nginx-module-xslt \
    && apk add --no-cache --upgrade "nginx>=1.30.7" \
    && nginx -v
USER 101
# The entrypoint renders /etc/nginx/templates/*.template with envsubst and, with this flag, exports NGINX_LOCAL_RESOLVERS.
ENV NGINX_ENTRYPOINT_LOCAL_RESOLVERS=1 \
    API_UPSTREAM=http://backend:8080
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /src/dist /usr/share/nginx/html
EXPOSE 8080
