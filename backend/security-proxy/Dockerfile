FROM node:22-bookworm-slim

ENV NODE_ENV=production
ENV HOST=0.0.0.0
WORKDIR /srv/security-proxy

COPY package.json ./
RUN npm install --omit=dev --no-audit --no-fund

COPY src ./src
USER node
EXPOSE 8080
CMD ["npm", "start"]
