# Production image: builds the React app, then serves it with Caddy.
# Caddy also gets the HTTPS certificate and forwards /api and /ws to nginx (see Caddyfile).

# ---- build ----
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY public ./public
COPY src ./src
# No source maps: smaller image, and the build needs less memory on a small server
ENV GENERATE_SOURCEMAP=false
RUN npm run build

# ---- serve ----
FROM caddy:2-alpine
COPY Caddyfile /etc/caddy/Caddyfile
COPY --from=build /app/build /srv
