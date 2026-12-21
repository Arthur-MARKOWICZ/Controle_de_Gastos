# Pacote de deploy: só arquivos (compose.yaml, VERSION, VERSION_FULL, IMAGENS.lock e scripts). Contexto = saída de montar-pacote.sh.
# O CMD existe só para `docker create` aceitar uma imagem FROM scratch; nada é executado.
FROM scratch
COPY . /
CMD ["/VERSION"]
