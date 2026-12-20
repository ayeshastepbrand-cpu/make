FROM node:22-alpine
WORKDIR /app
COPY package.json server.mjs security.mjs auth.mjs password-auth.mjs hls.mjs ./
USER node
ENV NODE_ENV=production
ENV PORT=8080
EXPOSE 8080
CMD ["node", "server.mjs"]
