FROM node:24-bookworm AS build
WORKDIR /app

ENV CARGO_HOME=/opt/cargo RUSTUP_HOME=/opt/rustup
ENV PATH=/opt/cargo/bin:$PATH
COPY rust-toolchain.toml ./
RUN curl -fsSLo /tmp/rustup-init.sh https://sh.rustup.rs \
    && sh /tmp/rustup-init.sh -y --profile minimal --default-toolchain none \
    && rm /tmp/rustup-init.sh \
    && rustup show

COPY package.json package-lock.json ./
RUN npm ci
COPY . .

ARG NEXT_PUBLIC_DYNAMIC_ENVIRONMENT_ID
ARG NEXT_PUBLIC_EVM_PAYMENT_WALLET_ADDRESS
ARG NEXT_PUBLIC_STRIPE_PUBLISHABLE_KEY
RUN npm run build && npm prune --omit=dev

FROM node:24-bookworm-slim AS runtime
WORKDIR /app
ENV NODE_ENV=production

COPY --from=build --chown=node:node /app/package.json ./
COPY --from=build --chown=node:node /app/node_modules ./node_modules
COPY --from=build --chown=node:node /app/.next ./.next
COPY --from=build --chown=node:node /app/public ./public
COPY --from=build /app/certs/ca-certificate.crt /app/certs/server-certificate.crt ./certs/

USER node
EXPOSE 8080
CMD ["npm", "start", "--", "--hostname", "0.0.0.0", "--port", "8080"]