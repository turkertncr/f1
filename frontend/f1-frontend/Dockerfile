# ── Stage 1: Build ──────────────────────────────────────────────
# Vite 7 needs Node >= 20.19 / 22.12
FROM node:22-alpine AS builder
WORKDIR /build

# Cache npm deps before copying source
COPY package.json package-lock.json ./
RUN npm ci

# The backend URL is baked into the bundle at build time (import.meta.env).
# A relative path works because nginx below proxies /api to the backend,
# so the browser only ever talks to one origin and CORS is not involved.
ARG VITE_BACKEND_URL=/api/v1
ENV VITE_BACKEND_URL=$VITE_BACKEND_URL
# .env is excluded by .dockerignore, so every VITE_* value needs an ARG here.
ARG VITE_APP_TITLE=Slipmetric
ENV VITE_APP_TITLE=$VITE_APP_TITLE

COPY . .
RUN npm run build

# ── Stage 2: Serve ──────────────────────────────────────────────
FROM nginx:1.27-alpine

COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=builder /build/dist /usr/share/nginx/html

EXPOSE 80
