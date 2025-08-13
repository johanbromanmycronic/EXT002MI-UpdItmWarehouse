/****************************************************************************************
 Extension Name:  EXT002MI/UpdItmWarehouse
 Type:            ExtendM3Transaction
 Script Author:   Frank Herman Wik
 Date:            2025-06-25
 Description:
    This transaction, EXT002MI/UpdItmWarehouse, updates item-warehouse dates (IDDT, ODDT) in MITBAL.
 Input fields:
    - WHLO: Warehouse (mandatory)
    - ITNO: Item number (mandatory)
    - IDDT: Last receipt date (optional)
    - ODDT: Last issue date (optional)

 Revision History:
 Date                  Changed By            Version         Description
 2025-06-25            Frank Herman Wik      1.0             Initial Release
*******************************************************************************************/
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

public class UpdItmWarehouse extends ExtendM3Transaction {
  private final MIAPI mi
  private final DatabaseAPI database
  private final ProgramAPI program
  private final LoggerAPI logger

  public UpdItmWarehouse(MIAPI mi, DatabaseAPI databaseAPI, ProgramAPI program, LoggerAPI logger) {
    this.mi = mi
    this.database = databaseAPI
    this.program = program
    this.logger = logger
  }

  public void main() {
    // Hashmap used to store API input other parameters.
    Map<String, String> parameters = new HashMap<String, String>()

    // Retrieve api input parameters, and do initial checks on data
    if (!retrieveInput(parameters)) {
      logger.debug("Initial checks returned false")
      return
    }

    // Update item-warehouse dates
    updateMITBAL(parameters)
  }

  /**
   * Checks if the item-warehouse combination exists in the MITBAL table.
   *
   * @param cono The company number.
   * @param whlo The warehouse.
   * @param itno The item number.
   * @return {@code true} if the item-warehouse exists in the database, {@code false} otherwise.
   */
  private boolean checkItemWarehouseExists(String cono, String whlo, String itno) {
    DBAction query = database.table("MITBAL").index("00").selection("MBITNO").build()
    DBContainer container = query.getContainer()

    container.set("MBCONO", Integer.parseInt(cono))
    container.set("MBWHLO", whlo)
    container.set("MBITNO", itno)

    return query.read(container)
  }

  /**
   * Update dates in MITBAL table.
   *
   * @param parameters  A hashmap containing all input parameters
   */
  private void updateMITBAL(Map<String, String> parameters) {
    DBAction query = database.table("MITBAL").index("00").build()
    DBContainer container = query.getContainer()

    container.set("MBCONO", Integer.parseInt(parameters.get("CONO")))
    container.set("MBWHLO", parameters.get("WHLO"))
    container.set("MBITNO", parameters.get("ITNO"))

    Closure<Boolean> updateCallBack = { LockedResult lockedResult ->
      // Update last receipt date if provided
      if (parameters.get("IDDT") != null && !parameters.get("IDDT").isEmpty()) {
        lockedResult.set("MBIDDT", Integer.parseInt(parameters.get("IDDT")))
      }

      // Update last issue date if provided
      if (parameters.get("ODDT") != null && !parameters.get("ODDT").isEmpty()) {
        lockedResult.set("MBODDT", Integer.parseInt(parameters.get("ODDT")))
      }

      // Update last modified information
      lockedResult.set("MBLMDT", Integer.parseInt(LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)))
      lockedResult.set("MBCHNO", ((int)lockedResult.get("MBCHNO")) + 1)
      lockedResult.set("MBCHID", program.getUser())

      lockedResult.update()
      return true
    }

    if (!query.readLock(container, updateCallBack)) {
      String errorMessage = "Could not update MITBAL with new values for item ${parameters.get("ITNO")} in warehouse ${parameters.get("WHLO")}"
      logger.debug(errorMessage)
      mi.error(errorMessage)
      return
    }

    // Construct success message with dates that were updated
    StringBuilder successMessage = new StringBuilder("MITBAL record updated successfully for item ${parameters.get('ITNO')} in warehouse ${parameters.get('WHLO')}")
    if (parameters.get("IDDT") != null && !parameters.get("IDDT").isEmpty()) {
      successMessage.append(" with last receipt date ${parameters.get('IDDT')}")
    }

    if (parameters.get("IDDT") != null && !parameters.get("IDDT").isEmpty() && parameters.get("ODDT") != null && !parameters.get("ODDT").isEmpty()) {
      if (parameters.get("ODDT") != null && !parameters.get("ODDT").isEmpty()) {
        successMessage.append(" and last issue date ${parameters.get('ODDT')}")
      }
    } else {
      if (parameters.get("ODDT") != null && !parameters.get("ODDT").isEmpty()) {
        successMessage.append(" with last issue date ${parameters.get('ODDT')}")
      }
    }

    logger.debug(successMessage.toString())
  }

  /**
   * Check if date is valid
   *
   * @param date Date to check
   * @param format Format of the date
   * @return true if valid date, false if not
   **/
  public boolean isDateValid(String date, String format) {
    try {
      LocalDate.parse(date, DateTimeFormatter.ofPattern(format))
      return true
    } catch (DateTimeParseException e) {
      return false
    }
  }

  /**
   * Retrieves and validates API input parameters. Return true if all input is valid, and false if it encounters invalid input.
   *
   * This method retrieves the API input parameters, and validates them. Checks are made to see
   * if mandatory fields have been filled in, and if fields are in the correct format. All input
   * parameters are stored in the parameters hashmap passed as input to this method. This method
   * returns true if all input fields are valid, and false if an invalid field was encountered.
   *
   * @param    parameters  A hashmap in which to store all API input parameters
   * @return   boolean     true if all input API input fields are valid, false if not
   */
  private boolean retrieveInput(Map<String, String> parameters) {
    String cono // Company
    String whlo // Warehouse (mandatory)
    String itno // Item number (mandatory)
    String iddt // Last receipt date (optional)
    String oddt // Last issue date (optional)

    // Company
    cono = String.valueOf((Integer)program.getLDAZD().CONO)

    // Warehouse
    whlo = mi.inData.get("WHLO") == null ? "" : mi.inData.get("WHLO").trim()
    if (whlo == "") {
      mi.error("Warehouse must be entered")
      return false
    }

    // Validate warehouse length
    if (whlo.length() > 3) {
      mi.error("Warehouse ${whlo} exceeds maximum length of 3 characters")
      return false
    }

    // Item number
    itno = mi.inData.get("ITNO") == null ? "" : mi.inData.get("ITNO").trim()
    if (itno == "") {
      mi.error("Item number must be entered")
      return false
    }

    // Validate item number length (typical M3 item number length is 15 characters)
    if (itno.length() > 15) {
      mi.error("Item number ${itno} exceeds maximum length of 15 characters")
      return false
    }

    // Last receipt date (optional)
    iddt = mi.inData.get("IDDT") == null ? "" : mi.inData.get("IDDT").trim()
    if (iddt != "" && iddt != "0" && !isDateValid(iddt, "yyyyMMdd")) {
      mi.error("Last receipt date ${iddt} is not a valid date in format YYYYMMDD or 0")
      return false
    }

    // Last issue date (optional)
    oddt = mi.inData.get("ODDT") == null ? "" : mi.inData.get("ODDT").trim()
    if (oddt != "" && oddt != "0" && !isDateValid(oddt, "yyyyMMdd")) {
      mi.error("Last issue date ${oddt} is not a valid date in format YYYYMMDD or 0")
      return false
    }

    // Check if at least one of the dates is provided
    if (iddt == "" && oddt == "") {
      mi.error("At least one date (IDDT - Last receipt date or ODDT - Last issue date) must be provided")
      return false
    }

    // Check if item-warehouse exists
    if (!checkItemWarehouseExists(cono, whlo, itno)) {
      mi.error("Item number ${itno} in warehouse ${whlo} does not exist")
      return false
    }

    // Store input parameters in <parameters> hashmap
    parameters.put("CONO", cono)
    parameters.put("WHLO", whlo)
    parameters.put("ITNO", itno)
    parameters.put("IDDT", iddt)
    parameters.put("ODDT", oddt)

    logger.debug("Input parameters: " + parameters)

    return true
  }
}