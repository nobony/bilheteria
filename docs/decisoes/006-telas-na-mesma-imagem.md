# 6. Telas na mesma imagem da API

## Contexto

As telas em React viram arquivos estáticos (HTML, CSS e JavaScript). Alguém precisa entregá-los ao navegador.

## Decisão

O `Containerfile` constrói as telas em uma etapa com Node e copia o resultado para dentro do `.jar`. O Spring Boot entrega as telas e a API no mesmo endereço. `PaginasController` devolve o `index.html` nas rotas das telas, para que abrir ou recarregar um link direto funcione.

## Consequências

- Uma imagem, um container e uma versão: a tela e a API são sempre do mesmo código.
- Tudo está no mesmo endereço, então não é preciso configurar CORS.
- Mudar uma cor obriga a reconstruir a imagem e reiniciar a API.
- O navegador pergunta pela página a cada visita (`Cache-Control: no-cache`), para nunca usar telas antigas com uma API nova. O custo é baixar de novo os arquivos da tela a cada carga completa.
- Uma rota de tela nova precisa ser acrescentada também no `PaginasController`.

## Alternativas

- **Container Nginx só para as telas:** permite atualizar as telas sem tocar na API, mas é mais um container para manter.
- **CDN ou hospedagem estática:** entrega mais rápida em muitos lugares, sem utilidade para uma demonstração local.
