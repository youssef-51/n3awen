# Contexte de build : frontend/
FROM node:20-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

# Caddy sert les fichiers statiques et route /api et /ws (voir infra/caddy/Caddyfile)
FROM caddy:2-alpine
COPY --from=build /app/dist /srv
