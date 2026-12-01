# Avisos de componentes de terceros

## PRoot

Porter Studio compila y empaqueta PRoot como un ejecutable independiente para Android ARM64/Bionic. La fuente utilizada es el fork público [berilevi/proot-static](https://github.com/berilevi/proot-static), fijado al commit:

`6f8ebfd8e24887dfba64c3f2d7d5fe9dc059b60e`

Ese repositorio se describe como una copia del proyecto PRoot con parches para Termux. PRoot está distribuido bajo GNU General Public License, versión 2 o posterior (GPL-2.0-or-later). La licencia completa está en el archivo `COPYING` del repositorio fijado.

El script `scripts/build-proot-android.sh` contiene el procedimiento de compilación y descarga exactamente ese commit. El workflow de Android compila los binarios en lugar de depender de un ejecutable descargado de un tercero.

## talloc

La compilación de PRoot utiliza la copia de talloc 2.4.2 incluida en el repositorio fijado. Consultar los archivos de licencia `COPYING.LESSER` y `COPYING.GPL-3` dentro de `third_party/talloc-2.4.2` para los términos aplicables.

## Distribución

Si se distribuye un APK que incluya PRoot, debe acompañarse de la información y el acceso al código fuente correspondiente y a los scripts de compilación, respetando las licencias anteriores. Este aviso identifica las fuentes y versiones utilizadas; no sustituye el texto completo de las licencias.
