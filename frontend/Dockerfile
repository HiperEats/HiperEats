# Build stage: produce the static files of the web UI.
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

# Runtime stage: nginx serves the web UI and forwards /api to the backend.
FROM nginx:1.31-alpine
# The security fixes of the Alpine packages of the base image (HE-864): the image is scanned in CI.
RUN apk upgrade --no-cache
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
