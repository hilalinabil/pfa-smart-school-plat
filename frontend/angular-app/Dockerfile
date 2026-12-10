# syntax=docker/dockerfile:1
# Edge image: Nginx serving the Angular application (README §5 "Nginx ... Angular static files").
# The Nginx configuration stays in infrastructure/nginx/nginx.conf (mounted by compose).

# ---------- Build stage ----------
FROM node:22-alpine AS build
WORKDIR /app

# Dependencies first, for layer caching
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund

COPY angular.json tsconfig*.json ./
COPY public/ public/
COPY src/ src/
RUN npx ng build --configuration production

# ---------- Runtime stage ----------
FROM nginx:1.30.7-alpine
COPY --from=build /app/dist/angular-app/browser/ /usr/share/nginx/html/
