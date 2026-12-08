import { ErrorEstado } from './Estados'

/**
 * Error al cargar una página (KAN-63): por ejemplo, el código de una ruta perezosa no llegó (red
 * caída o un deploy nuevo cambió los nombres de los archivos). En lugar de una pantalla en blanco,
 * el error genérico con Reintentar, que recarga la página para traer los archivos vigentes. Nada del
 * error se muestra: solo el mensaje traducido.
 */
export function ErrorRuta() {
  return <ErrorEstado onReintentar={() => window.location.reload()} />
}
