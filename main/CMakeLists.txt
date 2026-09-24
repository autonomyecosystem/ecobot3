idf_component_register(SRCS "main.c" INCLUDE_DIRS "." "${CMAKE_CURRENT_BINARY_DIR}")
if((ECOBOT_BOARD STREQUAL "d1mini_mx1919" AND NOT CONFIG_ECOBOT_BOARD_MX1919_D1MINI) OR
   (ECOBOT_BOARD STREQUAL "esp12e_l293d" AND NOT CONFIG_ECOBOT_BOARD_MOTORSHIELD_L293D) OR
   (ECOBOT_BOARD STREQUAL "d1mini_dual_pwm" AND NOT CONFIG_ECOBOT_BOARD_D1MINI_DUAL_PWM))
    message(FATAL_ERROR "Board identity differs from sdkconfig. Use tools/build-firmware.sh with the matching board.")
endif()
set(web_header "${CMAKE_CURRENT_BINARY_DIR}/web_assets.h")
add_custom_command(OUTPUT "${web_header}"
    COMMAND ${PYTHON} "${PROJECT_DIR}/tools/generate_web_assets.py"
        --src "${PROJECT_DIR}/assets" --out "${web_header}"
        --auto-guide "${CONFIG_ECOBOT_OPEN_AUTO_GUIDE}"
    DEPENDS "${PROJECT_DIR}/tools/generate_web_assets.py"
        "${PROJECT_DIR}/assets/index.html" "${PROJECT_DIR}/assets/virtualjoystick.js"
        "${PROJECT_DIR}/assets/control.js" "${PROJECT_DIR}/assets/update.html"
    VERBATIM)
add_custom_target(ecobot_web_assets DEPENDS "${web_header}")
add_dependencies(${COMPONENT_LIB} ecobot_web_assets)
