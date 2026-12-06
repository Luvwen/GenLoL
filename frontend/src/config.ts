// Solo valores públicos: todo lo que empieza con VITE_ termina en el bundle del navegador.
export const API_URL: string = import.meta.env.VITE_API_URL ?? 'http://localhost:8080'
